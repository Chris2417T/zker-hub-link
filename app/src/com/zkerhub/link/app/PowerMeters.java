package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * The other nineteen analog meters' draw plans (power-meters M9, from proposal-05): pure Java, no Android class, in the pattern of {@link PowerMeter}. Each meter
 * is laid out on its own board ({@link Theme#POWER_M_BOARD}), scaled uniformly into the box it is given and centred, so it is never squashed; every number is a
 * {@link Theme} value, every colour a day or night token (the HUD passes night only), the user's colours, or one of those with an alpha or one of those with an alpha, or the colour by level
 * colour. No meter draws a needle shade (M7): a needle is a hairline and a hollow hub, and the growth glow is drawn after it. Glow while rising is rings of
 * circles of falling alpha at the leading end (no shader, no blur), and the colour by level (power-bar D12) is short pieces, each the colour {@link PowerColour#colourAt} gives at its place on the scale;
 * the zone meters (3, shift, eco) keep their zone colours in both modes, through the same function.
 */
final class PowerMeters {
    private PowerMeters() {
    }

    /** The plan of the meter {@code look.hudLook} for a box {@code w} by {@code h}; {@code rise} is the rise strength 0 to 1 the glide reports. */
    static List<PowerMeter.Op> plan(PowerBar.Look look, float w, float h, boolean night, double accel, double regen, float textScale, double rise) {
        B b = new B(look, w, h, night, accel, regen, textScale, rise);
        // the offset from the first meter's Look id, in the order of Theme.POWER_LOOK_NAMES
        switch (look.hudLook - PowerBar.LOOK_DIAL) {
            case 0:
                b.dial();
                break;
            case 1:
                b.half();
                break;
            case 2:
                b.zoned();
                break;
            case 3:
                b.vertical();
                break;
            case 4:
                b.twin();
                break;
            case 5:
                b.digital();
                break;
            case 6:
                b.minimal();
                break;
            case 7:
                b.segmented();
                break;
            case 8:
                b.shift();
                break;
            case 9:
                b.split();
                break;
            case 10:
                b.eco();
                break;
            case 11:
                b.ruler();
                break;
            case 12:
                b.rings();
                break;
            case 13:
                b.matrix();
                break;
            case 14:
                b.tape();
                break;
            case 15:
                b.glowRing();
                break;
            case 16:
                b.blade();
                break;
            case 17:
                b.chevrons();
                break;
            case 19:
                b.ladder();
                break;
            case 20:
                b.drum();
                break;
            default:
                b.orbit();
                break;
        }
        return b.out;
    }

    /** The colour with this alpha (0 to 1), its own colour channels kept. */
    static int alpha(int colour, double a) {
        return (colour & Theme.POWER_ALPHA_KEEP) | (Math.round(Theme.ALPHA_MAX * (float) Math.max(0, Math.min(1, a))) << Theme.POWER_ALPHA_SHIFT);
    }

    /** Marks a step as a filled part of the look (a bar, an arc, a lit light): the centre screen may outline it when Stand out on the map is on (power-bar D26a); the plan is the same either way. */
    static PowerMeter.Op lit(PowerMeter.Op op) {
        return part(op, PowerMeter.PART_FILL);
    }

    /** Says what a step is ({@code PowerMeter.PART_*}): the centre screen's glow and outline go by it (power-bar D26b 3); the plan is the same either way. */
    static PowerMeter.Op part(PowerMeter.Op op, int part) {
        op.part = part;
        return op;
    }

    /** The rise glow's strength 0 to 1 for the look and the acceleration share: the glide's rise strength times the user's strength, only while there is acceleration and the option is on. */
    static double glowOf(PowerBar.Look look, double accel, double rise) {
        return look.riseGlow && accel >= Theme.POWER_ZERO_SHARE ? Math.max(0, Math.min(1, rise)) * look.riseStr / Theme.PERCENT : 0;
    }

    /**
     * An arc in box pixels from {@code d0} to {@code d1} degrees whose colour runs from {@code u0} to {@code u1} of the side's length: one arc of the side's colour when it is Fixed,
     * else short pieces, each the colour at its middle ({@link PowerColour#colourAt}); made when the plan is, never in a draw. Its pieces are filled parts (they get the outline).
     */
    static void runPx(List<PowerMeter.Op> out, PowerBar.Look look, boolean accelSide, float cx, float cy, float r, float stroke, double d0, double d1, double u0, double u1, boolean round) {
        if (Math.abs(d1 - d0) < Theme.POWER_M_MIN_DEG) {
            return;
        }
        if (!PowerColour.stepped(look)) {
            out.add(lit(new PowerMeter.Op(PowerMeter.ARC, PowerColour.colourAt(look, accelSide, 0), cx, cy, r, (float) d0, (float) (d1 - d0), 0, stroke, round, null, 0)));
            return;
        }
        int n = Math.max(1, (int) Math.ceil(Math.abs(d1 - d0) / Theme.POWER_M_END_STEP_DEG));
        int first = out.size() + 1;
        double sign = d1 >= d0 ? 1 : -1;
        for (int i = 0; i < n; i++) {
            double f0 = i / (double) n;
            double f1 = (i + 1) / (double) n;
            double lap = i < n - 1 ? Theme.POWER_M_END_LAP_DEG * sign : 0;
            double from = d0 + (d1 - d0) * f0;
            out.add(lit(new PowerMeter.Op(PowerMeter.ARC, PowerColour.colourAt(look, accelSide, u0 + (u1 - u0) * (f0 + f1) / 2), cx, cy, r, (float) from, (float) (d0 + (d1 - d0) * f1 + lap - from), 0, stroke,
                    round && (i == 0 || i == n - 1), null, 0)));
            out.get(out.size() - 1).group = first;
        }
    }

    /** Soft glow rings round a point in box pixels: circles from {@code r} down, each of the colour at a low alpha, then a white core; the radius is cut to keep it inside the {@code w} by {@code h} box. */
    static void haloPx(List<PowerMeter.Op> out, float px, float py, float r, int colour, double k, float w, float h) {
        float max = Math.min(Math.min(px, py), Math.min(w - px, h - py));
        float big = Math.min(r, max);
        if (k <= 0 || big < Theme.POWER_M_HALO_MIN_PX) {
            return;
        }
        int n = Theme.POWER_M_HALO_RINGS;
        for (int i = 0; i < n; i++) {
            out.add(part(new PowerMeter.Op(PowerMeter.CIRCLE, alpha(colour, Theme.POWER_M_HALO_LAYER * k), px, py, big * (n - i) / n, 0, 0, 0, 0, false, null, 0), PowerMeter.PART_SOFT));
        }
        out.add(part(new PowerMeter.Op(PowerMeter.CIRCLE, alpha(Theme.POWER_M_WHITE, Theme.POWER_M_HALO_CORE * k), px, py, big * (float) Theme.POWER_M_HALO_CORE_R, 0, 0, 0, 0, false, null, 0), PowerMeter.PART_SOFT));
    }

    /** A geometry array of {@link Theme} read slot by slot in order, so a meter names each number it uses and writes no index. */
    private static final class Slots {
        private final float[] values;
        private int at;

        Slots(float[] values) {
            this.values = values;
        }

        double next() {
            return values[at++];
        }
    }

    /** The plan builder: the board's scale and offset, the shares, the colours, and the ops added in board numbers. */
    private static final class B {
        final PowerBar.Look look;
        final List<PowerMeter.Op> out = new ArrayList<>();
        final float w;
        final float h;
        final float textScale;
        final float s;
        final float ox;
        final float oy;
        /** The scale position of the value, 0 to 1 with zero at 0.5 (acceleration above, regeneration below), its size, the side and the share of each. */
        /** Both sides share the scale (zero in the middle), or the Show setting gives it to one side whole (zero at the start). */
        final boolean both;
        final double zt;
        final double t;
        final double mag;
        final boolean sideA;
        final double a;
        final double rg;
        final int ink;
        final int muted;
        final boolean night;
        final int bg;
        final int track;
        final int accelC;
        final int regenC;
        /** The strength of the growth glow now, 0 for none: the rise strength times the user's strength, and only for the acceleration side. */
        final double glowK;
        /** The alpha the next bar's pieces are drawn with (1 for opaque): a soft body is one translucent piece, never overlapped pieces. */
        double barAlpha = 1;

        B(PowerBar.Look look, float w, float h, boolean night, double accel, double regen, float textScale, double rise) {
            this.look = look;
            this.w = w;
            this.h = h;
            this.textScale = textScale;
            float[] board = Theme.POWER_M_BOARD[look.hudLook - PowerBar.LOOK_DIAL];
            s = Math.min(w / board[0], h / board[1]);
            ox = (w - board[0] * s) / 2;
            oy = (h - board[1] * s) / 2;
            int mode = night ? 1 : 0;
            ink = Theme.POWER_METER_INK[mode];
            muted = Theme.POWER_METER_MUTED[mode];
            this.night = night;
            bg = Theme.POWER_METER_BG[mode];
            track = PowerBar.trackColour(look.track, look.vis);
            accelC = PowerColour.base(look, true);
            regenC = PowerColour.base(look, false);
            both = look.show == PowerBar.SHOW_BOTH;
            a = accel > 0 && look.show != PowerBar.SHOW_REGEN ? Math.min(1, accel) : 0;
            rg = regen > 0 && look.show != PowerBar.SHOW_ACCEL ? Math.min(1, regen) : 0;
            boolean aReal = a >= Theme.POWER_ZERO_SHARE;
            boolean rgReal = rg >= Theme.POWER_ZERO_SHARE;
            sideA = both ? (aReal || (!rgReal && (a > 0 || rg <= 0))) : look.show == PowerBar.SHOW_ACCEL;
            mag = sideA ? a : rg;
            zt = both ? Theme.POWER_M_ZERO_AT : 0;
            t = both ? Theme.POWER_M_ZERO_AT + Theme.POWER_M_ZERO_AT * (sideA ? a : -rg) : mag;
            glowK = sideA ? glowOf(look, a, rise) : 0;
        }

        /* ------------------------------------------------------------ board to box */

        float X(double x) {
            return ox + (float) x * s;
        }

        float Y(double y) {
            return oy + (float) y * s;
        }

        float L(double len) {
            return (float) len * s;
        }

        static double px(double cx, double r, double deg) {
            return cx + r * Math.sin(Math.toRadians(deg));
        }

        static double py(double cy, double r, double deg) {
            return cy - r * Math.cos(Math.toRadians(deg));
        }

        static double ang(double a0, double a1, double u) {
            return a0 + (a1 - a0) * u;
        }

        /* ------------------------------------------------------------ colours */

        /** The colour of a side at {@code u} of its own full length: the one colour function of every look ({@link PowerColour#colourAt}). */
        int colAt(boolean accelSide, double u) {
            return PowerColour.colourAt(look, accelSide, u, night);
        }

        /** An absolute alpha of a part that sits on the track grey, scaled by Track opacity against its default, so the part is today's at the default and none at 0 (power-bar D14a). */
        double followTrack(double alpha) {
            return alpha * look.track / Theme.POWER_TRACK_DEFAULT;
        }

        /** A faint part's colour with its alpha lifted by this place's Visibility, by the class of the part (power-bar D14a): the one lift, never a per-meter rule. */
        int vis(int colour, int cls) {
            return PowerColour.lift(colour, cls, look.vis);
        }

        private void add(PowerMeter.Op op) {
            out.add(op);
        }

        /** Marks the part just added as a filled part of the look (by what it is, never by its colour): the centre screen outlines it when Stand out on the map is on (power-bar D13). */
        private void fill() {
            part(PowerMeter.PART_FILL);
        }

        /** Says what the part just added is ({@code PowerMeter.PART_*}): by what it is, never by its colour. */
        private void part(int part) {
            out.get(out.size() - 1).part = part;
        }

        /** The colour at scale position {@code tc} (0 to 1, zero at 0.5). */
        int at(double tc) {
            return both ? colAt(tc >= Theme.POWER_M_ZERO_AT, Math.abs(tc - Theme.POWER_M_ZERO_AT) * 2) : colAt(sideA, tc);
        }

        int tip() {
            // Fixed draws a zone meter's tip in its own colour, as it always did; only by level does the tip follow the zone
            return mag < Theme.POWER_ZERO_SHARE ? muted : !look.levelColour && PowerColour.zone(look) >= 0 ? PowerColour.base(look, sideA) : at(t);
        }

        /** The ink of a figure: the muted one while the value is under the zero share. */
        int figureInk() {
            return mag < Theme.POWER_ZERO_SHARE ? muted : ink;
        }

        String word() {
            return mag < Theme.POWER_ZERO_SHARE ? Theme.POWER_M_IDLE : sideA ? Theme.POWER_M_POWER_WORD : Theme.POWER_M_CHARGE_WORD;
        }

        String figure() {
            return PowerMeter.figure(a, rg);
        }

        /* ------------------------------------------------------------ ops */

        void arc(double cx, double cy, double r, double d0, double d1, double width, int colour, boolean round) {
            if (Math.abs(d1 - d0) < Theme.POWER_M_MIN_DEG) {
                return;
            }
            add(new PowerMeter.Op(PowerMeter.ARC, colour, X(cx), Y(cy), L(r), (float) d0, (float) (d1 - d0), 0, L(width), round, null, 0));
        }

        void line(double x1, double y1, double x2, double y2, double width, int colour) {
            add(new PowerMeter.Op(PowerMeter.LINE, colour, X(x1), Y(y1), X(x2), Y(y2), 0, 0, L(width), true, null, 0));
        }

        void tick(double cx, double cy, double r0, double r1, double deg, double width, int colour) {
            line(px(cx, r0, deg), py(cy, r0, deg), px(cx, r1, deg), py(cy, r1, deg), width, colour);
        }

        void dot(double x, double y, double r, int colour) {
            add(new PowerMeter.Op(PowerMeter.CIRCLE, colour, X(x), Y(y), L(r), 0, 0, 0, 0, false, null, 0));
        }

        void ring(double x, double y, double r, double width, int colour) {
            add(new PowerMeter.Op(PowerMeter.CIRCLE, colour, X(x), Y(y), L(r), 0, 0, 0, L(width), false, null, 0));
        }

        void rect(double x, double y, double rw, double rh, double radius, int colour) {
            add(new PowerMeter.Op(PowerMeter.RECT, colour, X(x), Y(y), X(x + rw), Y(y + rh), L(radius), 0, 0, false, null, 0));
        }

        void frame(double x, double y, double rw, double rh, double radius, double width, int colour) {
            add(new PowerMeter.Op(PowerMeter.RECT, colour, X(x), Y(y), X(x + rw), Y(y + rh), L(radius), 0, L(width), false, null, 0));
        }

        void tri(double x1, double y1, double x2, double y2, double x3, double y3, int colour) {
            add(new PowerMeter.Op(PowerMeter.FLAG, colour, X(x1), Y(y1), X(x2), Y(y2), X(x3), Y(y3), 0, false, null, 0));
        }

        /** A text on the middle of its line {@code y} (board), at least the least size; dropped when it does not fit or would cover another (PowerMeter.text). */
        void text(String text, double x, double y, double size, int align, int colour) {
            double base = y + (Theme.POWER_METER_ASCENT - Theme.POWER_METER_DESCENT) / 2 * size;
            PowerMeter.text(out, text, X(x), Y(base), (float) size, s, textScale, align, colour, w, h);
        }

        /** As {@link #text}, in the bold face: the op carries the flag the replay sets the typeface from. */
        void boldText(String text, double x, double y, double size, int align, int colour) {
            int n = out.size();
            text(text, x, y, size, align, colour);
            if (out.size() > n) {
                out.get(n).bold = true;
            }
        }

        /** The smooth step 0 to 1 of {@code u} (0 below 0, 1 above 1). */
        static double smooth(double u) {
            double k = Math.max(0, Math.min(1, u));
            return k * k * (2 * (1 - k) + 1);
        }

        /** The tape's fade: 1 within {@code in} board units of the pointer, 0 from {@code outer}, smooth between; the ends fade by alpha on the marks themselves. */
        double tapeFade(double dy, double in, double outer) {
            double d = Math.abs(dy);
            return d <= in ? 1 : d >= outer ? 0 : smooth((outer - d) / (outer - in));
        }

        /** The tape's word under the figure: the short ones of the sweep's labels, or IDLE at rest. */
        String tapeWord() {
            return mag < Theme.POWER_ZERO_SHARE ? Theme.POWER_M_IDLE : sideA ? Theme.POWER_METER_POWER_TEXT : Theme.POWER_METER_CHARGE_TEXT;
        }

        /** The tape's first value: zero for one side, minus one in Both. */
        private double tapeFirst() {
            return both ? -1 : 0;
        }

        /** The number of steps of the tape from its first value to 1. */
        int tapeSteps() {
            return (int) Math.round((1 - tapeFirst()) / Theme.POWER_M_TAPE_STEP);
        }

        /** The tape value at step {@code i}. */
        double tapeValue(int i) {
            return tapeFirst() + i * Theme.POWER_M_TAPE_STEP;
        }

        /** The numeral of step {@code i}: the value in per cent, never signed. */
        String tapeLabel(int i) {
            return Long.toString(Math.round(Math.abs(tapeValue(i)) * Theme.PERCENT));
        }

        /** Whether the minor ticks are far enough apart to draw. */
        boolean tapeMinors(double perUnit) {
            return Theme.POWER_M_TAPE_STEP * perUnit * s >= Theme.POWER_M_TAPE_MINOR_MIN_PX;
        }

        /** The colour at tape value {@code v}: the colour of its own side at its own level. */
        int tapeColour(double v) {
            return both ? v >= 0 ? colAt(true, Math.min(1, v)) : colAt(false, Math.min(1, -v)) : colAt(sideA, Math.max(0, Math.min(1, v)));
        }

        /** Whether the numerals show: Labels and Marks are on and the widest numeral at its drawn size fits the column ({@code right} px) and the spacing of the 25 % steps; all or none. */
        boolean tapeNumerals(double labelSize, double perUnit, double right) {
            double drawn = Math.max(Theme.POWER_METER_MIN_TEXT_PX, labelSize * s) * textScale;
            return look.labels && look.marks && PowerMeter.textWidth(Theme.POWER_M_TAPE_FIT, (float) drawn) <= right
                    && (Theme.POWER_METER_ASCENT + Theme.POWER_METER_DESCENT) * drawn <= Theme.POWER_M_TAPE_MAJOR * Theme.POWER_M_TAPE_STEP * perUnit * s;
        }

        /**
         * The strip from the tape's zero to the pointer at each of the {@code xw} pairs (x, width): cut to the fade window, in short pieces each coloured at its own tape value and
         * faded with the tape. The pieces are parts of one shape, marked as filled parts (the centre screen outlines them).
         */
        void strip(double yc, double perUnit, double sv, double fadeIn, double fadeOut, double... xw) {
            if (mag < Theme.POWER_ZERO_SHARE) {
                return;
            }
            double yZero = yc + sv * perUnit;
            double lo = Math.max(Math.min(yZero, yc), yc - fadeOut);
            double hi = Math.min(Math.max(yZero, yc), yc + fadeOut);
            if (hi - lo <= Theme.POWER_M_MIN_LEN) {
                return;
            }
            int n = Math.max(1, (int) Math.ceil((hi - lo) / Theme.POWER_M_END_STEP_LEN));
            int[] first = new int[xw.length / 2];
            for (int i = 0; i < n; i++) {
                double f0 = lo + (hi - lo) * i / n;
                double f1 = lo + (hi - lo) * (i + 1) / n;
                double al = tapeFade((f0 + f1) / 2 - yc, fadeIn, fadeOut);
                if (al <= Theme.POWER_M_TAPE_ALPHA_MIN) {
                    continue;
                }
                int c = tapeColour(sv - ((f0 + f1) / 2 - yc) / perUnit);
                double lap = al >= 1 && i < n - 1 ? Theme.POWER_M_END_LAP_LEN : 0;
                for (int k = 0; k < xw.length; k += 2) {
                    clipped(false, lo, hi - lo, xw[k], xw[k + 1], 0, f0, f1 + lap, alpha(c, al));
                    fill();
                    if (first[k / 2] == 0) {
                        first[k / 2] = out.size();
                    }
                    out.get(out.size() - 1).group = first[k / 2];
                }
            }
        }

        /** The small labels CHG and PWR in the two colours, when labels are on. */
        void sides(double xl, double xr, double y, double size) {
            if (look.labels && (both || !sideA)) {
                text(Theme.POWER_METER_CHARGE_TEXT, xl, y, size, PowerMeter.CENTRE, regenC);
            }
            if (look.labels && (both || sideA)) {
                text(Theme.POWER_METER_POWER_TEXT, xr, y, size, PowerMeter.CENTRE, accelC);
            }
        }

        /** The scale's label at the {@code k}th of five marks: 100 50 0 50 100 with both sides, 0 25 50 75 100 with one. */
        String scale(int k) {
            return both ? Theme.POWER_M_SCALE[k] : Theme.POWER_M_SCALE_ONE[k];
        }

        /** A rim fill, from {@code d0} to {@code d1} degrees, with the colour running from {@code u0} to {@code u1} of the side's length; one arc when the colour is Fixed. */
        void run(double cx, double cy, double r, double width, double d0, double d1, double u0, double u1, boolean accelSide, boolean round) {
            if (Math.abs(d1 - d0) < Theme.POWER_M_MIN_DEG) {
                return;
            }
            colAt(accelSide, u0);
            runPx(out, look, accelSide, X(cx), Y(cy), L(r), L(width), d0, d1, u0, u1, round);
        }

        /** The value's fill of a dial where zero is the middle of the scale: from the zero to the value. */
        void fillMid(double cx, double cy, double r, double width, double a0, double a1, boolean round) {
            if (mag > 0) {
                run(cx, cy, r, width, ang(a0, a1, zt), ang(a0, a1, t), 0, mag, sideA, round);
            }
        }

        /** The same along a line (a bar, a ruler, a tape): short pieces between {@code from} and {@code to} on one axis, the colour running {@code u0} to {@code u1}. */
        void bar(boolean horizontal, double from, double to, double cross, double thick, double radius, double u0, double u1, boolean accelSide) {
            double lo = Math.min(from, to);
            double len = Math.abs(to - from);
            if (len < Theme.POWER_M_MIN_LEN) {
                return;
            }
            boolean flip = to < from;
            if (!PowerColour.stepped(look)) {
                piece(horizontal, lo, len, cross, thick, Math.min(radius, len / 2), colAt(accelSide, u0));
                return;
            }
            int n = Math.max(1, (int) Math.ceil(len / Theme.POWER_M_END_STEP_LEN));
            int first = out.size() + 1;
            double corner = Math.min(radius, len / 2);
            for (int i = 0; i < n; i++) {
                double f0 = i / (double) n;
                double f1 = (i + 1) / (double) n;
                double u = flip ? u1 + (u0 - u1) * (f0 + f1) / 2 : u0 + (u1 - u0) * (f0 + f1) / 2;
                double lap = i < n - 1 && barAlpha >= 1 ? Theme.POWER_M_END_LAP_LEN : 0;
                int c = colAt(accelSide, u);
                clipped(horizontal, lo, len, cross, thick, corner, lo + len * f0, lo + len * f1 + lap, barAlpha < 1 ? alpha(c, barAlpha) : c);
                fill();
                out.get(out.size() - 1).group = first;
            }
        }

        /** The whole rounded fill, shown only between {@code from} and {@code to} along its length: a shaded fill is pieces of one shape, so its ends keep their corners. */
        private void clipped(boolean horizontal, double at, double len, double cross, double thick, double radius, double from, double to, int colour) {
            if (horizontal) {
                add(new PowerMeter.Op(PowerMeter.CLIPPED, colour, X(at), Y(cross), X(at + len), Y(cross + thick), L(radius), X(from), X(to), false, null, 0));
            } else {
                add(new PowerMeter.Op(PowerMeter.CLIPPED, colour, X(cross), Y(at), X(cross + thick), Y(at + len), L(radius), Y(from), Y(to), true, null, 0));
            }
        }

        private void piece(boolean horizontal, double at, double len, double cross, double thick, double radius, int colour) {
            int c = barAlpha < 1 ? alpha(colour, barAlpha) : colour;
            if (horizontal) {
                rect(at, cross, len, thick, radius, c);
            } else {
                rect(cross, at, thick, len, radius, c);
            }
            fill();
        }

        /** Soft glow rings round a point: circles from {@code r} down, each of the colour at a low alpha, then a white core; kept inside the box. */
        void halo(double x, double y, double r, int colour, double k) {
            haloPx(out, X(x), Y(y), L(r), colour, k, w, h);
        }

        /** Glow while rising at the value's leading end, after every other mark of the meter (never behind a needle). */
        void glow(double x, double y, double r) {
            glow(x, y, r, tip());
        }

        /** The same in a colour the meter gives: the zoned sweep's glow is its own zone colour, the zone meters' colours come from the same function. */
        void glow(double x, double y, double r, int colour) {
            if (glowK > Theme.POWER_M_GLOW_MIN) {
                halo(x, y, r * (Theme.POWER_M_GLOW_BASE + Theme.POWER_M_GLOW_GROW * glowK), colour, glowK);
            }
        }

        /** A hairline needle with a hollow hub: no shade, no fill behind it. */
        void needle(double cx, double cy, double len, double tail, double deg, double width, double hub, double centre, int colour) {
            line(px(cx, -tail, deg), py(cy, -tail, deg), px(cx, len, deg), py(cy, len, deg), width, colour);
            ring(cx, cy, hub, width, colour);
            dot(cx, cy, centre, colour);
        }

        /* ------------------------------------------------------------ 7 Dial 270 */

        /** g: cx, cy, a0, a1, r, track w, fill w, tick r0 major, r0 minor, r1, w major, w minor, label r, label size, needle len, tail, w, hub r, dot r, glow r, side size, chg x, pwr x, side y. */
        void dial() {
            Slots g = new Slots(Theme.POWER_M_DIAL);
            double kCx = g.next();
            double kCy = g.next();
            double kA0 = g.next();
            double kA1 = g.next();
            double kR = g.next();
            double kTrackW = g.next();
            double kFillW = g.next();
            double kTickR0Major = g.next();
            double kR0Minor = g.next();
            double kR1 = g.next();
            double kWMajor = g.next();
            double kWMinor = g.next();
            double kLabelR = g.next();
            double kLabelSize = g.next();
            double kNeedleLen = g.next();
            double kTail = g.next();
            double kW = g.next();
            double kHubR = g.next();
            double kDotR = g.next();
            double kGlowR = g.next();
            double kSideSize = g.next();
            double kChgX = g.next();
            double kPwrX = g.next();
            double kSideY = g.next();
            double cx = kCx;
            double cy = kCy;
            arc(cx, cy, kR, kA0, kA1, kTrackW, track, true);
            part(PowerMeter.PART_EMPTY);
            fillMid(cx, cy, kR, kFillW, kA0, kA1, true);
            if (look.marks) {
                for (int i = 0; i <= Theme.POWER_M_TICKS; i++) {
                    boolean major = i % 2 == 0;
                    double deg = ang(kA0, kA1, i / (double) Theme.POWER_M_TICKS);
                    tick(cx, cy, major ? kTickR0Major : kR0Minor, kR1, deg, major ? kWMajor : kWMinor, muted);
                    if (look.labels && major) {
                        text(scale(i / 2), px(cx, kLabelR, deg), py(cy, kLabelR, deg), kLabelSize, PowerMeter.CENTRE, muted);
                    }
                }
            }
            sides(kChgX, kPwrX, kSideY, kSideSize);
            double deg = ang(kA0, kA1, t);
            needle(cx, cy, kNeedleLen, kTail, deg, kW, kHubR, kDotR, ink);
            glow(px(cx, kR, deg), py(cy, kR, deg), kGlowR);
        }

        /* ------------------------------------------------------------ 8 Half-moon */

        /** g: cx, cy, a0, a1, r, band w, zero tick r0, r1, mark r0, major r1, minor r1, needle len, w, hub r, dot r, glow r, label size, chg x, pwr x, label y, figure size, figure y. */
        void half() {
            Slots g = new Slots(Theme.POWER_M_HALF);
            double kCx = g.next();
            double kCy = g.next();
            double kA0 = g.next();
            double kA1 = g.next();
            double kR = g.next();
            double kBandW = g.next();
            double kZeroTickR0 = g.next();
            double kR1 = g.next();
            double kMarkR0 = g.next();
            double kMajorR1 = g.next();
            double kMinorR1 = g.next();
            double kNeedleLen = g.next();
            double kW = g.next();
            double kHubR = g.next();
            double kDotR = g.next();
            double kGlowR = g.next();
            double kLabelSize = g.next();
            double kChgX = g.next();
            double kPwrX = g.next();
            double kLabelY = g.next();
            double kFigureSize = g.next();
            double kFigureY = g.next();
            double cx = kCx;
            double cy = kCy;
            arc(cx, cy, kR, kA0, kA1, kBandW, track, false);
            part(PowerMeter.PART_EMPTY);
            fillMid(cx, cy, kR, kBandW, kA0, kA1, false);
            tick(cx, cy, kZeroTickR0, kR1, ang(kA0, kA1, zt), kW, ink);
            if (look.marks) {
                for (int i = 0; i <= Theme.POWER_M_TICKS; i++) {
                    tick(cx, cy, kMarkR0, i % 2 == 0 ? kMajorR1 : kMinorR1, ang(kA0, kA1, i / (double) Theme.POWER_M_TICKS), i % 2 == 0 ? kW : kW / 2, muted);
                }
            }
            text(figure() + Theme.POWER_M_PERCENT, cx, kFigureY, kFigureSize, PowerMeter.CENTRE, figureInk());
            sides(kChgX, kPwrX, kLabelY, kLabelSize);
            double deg = ang(kA0, kA1, t);
            needle(cx, cy, kNeedleLen, 0, deg, kW, kHubR, kDotR, ink);
            glow(px(cx, kR, deg), py(cy, kR, deg), kGlowR);
        }

        /* ------------------------------------------------------------ 9 Zoned sweep */

        /** g: cx, cy, a0, a1, r, w, sep r0, sep r1, mark r0, mark r1, mark w, glow r, pointer tip r, base r, base half, figure size, figure y, small size, small y, sep w, dim alpha. */
        void zoned() {
            Slots g = new Slots(Theme.POWER_M_ZONED);
            double kCx = g.next();
            double kCy = g.next();
            double kA0 = g.next();
            double kA1 = g.next();
            double kR = g.next();
            double kW = g.next();
            double kSepR0 = g.next();
            double kSepR1 = g.next();
            double kMarkR0 = g.next();
            double kMarkR1 = g.next();
            double kMarkW = g.next();
            double kGlowR = g.next();
            double kPointerTipR = g.next();
            double kBaseR = g.next();
            double kBaseHalf = g.next();
            double kFigureSize = g.next();
            double kFigureY = g.next();
            double kSmallSize = g.next();
            double kSmallY = g.next();
            double kSepW = g.next();
            double kDimAlpha = g.next();
            double cx = kCx;
            double cy = kCy;
            double[][] zones = both ? Theme.POWER_M_ZONES : sideA ? Theme.POWER_M_ZONES_ACCEL : Theme.POWER_M_ZONES_REGEN;
            int[] colours = new int[zones.length];
            for (int i = 0; i < zones.length; i++) {
                // each zone is a band: the regeneration's colour, or the acceleration's, amber, red (the same in both colour modes)
                int band = both ? i - 1 : sideA ? i : -1;
                colours[i] = band < 0 ? regenC : PowerColour.zoneColour(look, band, night);
            }
            double lo = Math.min(zt, t);
            double hi = Math.max(zt, t);
            for (int i = 0; i < zones.length; i++) {
                arc(cx, cy, kR, ang(kA0, kA1, zones[i][0]), ang(kA0, kA1, zones[i][1]), kW, vis(alpha(colours[i], kDimAlpha), PowerColour.ZONE), false);
                part(PowerMeter.PART_EMPTY);
                double from = Math.max(zones[i][0], lo);
                double to = Math.min(zones[i][1], hi);
                if (mag > 0 && to > from) {
                    arc(cx, cy, kR, ang(kA0, kA1, from), ang(kA0, kA1, to), kW, colours[i], false);
                    fill();
                }
                if (zones[i][0] > 0) {
                    tick(cx, cy, kSepR0, kSepR1, ang(kA0, kA1, zones[i][0]), kSepW, bg);
                    part(PowerMeter.PART_CUT);
                }
            }
            if (look.marks) {
                for (int i = 0; i <= Theme.POWER_M_TICKS; i += 2) {
                    tick(cx, cy, kMarkR0, kMarkR1, ang(kA0, kA1, i / (double) Theme.POWER_M_TICKS), kMarkW, muted);
                }
            }
            double deg = ang(kA0, kA1, t);
            double bx = px(cx, kBaseR, deg);
            double by = py(cy, kBaseR, deg);
            double hx = Math.cos(Math.toRadians(deg));
            double hy = Math.sin(Math.toRadians(deg));
            tri(px(cx, kPointerTipR, deg), py(cy, kPointerTipR, deg), bx - kBaseHalf * hx, by - kBaseHalf * hy, bx + kBaseHalf * hx, by + kBaseHalf * hy, ink);
            text(figure() + Theme.POWER_M_PERCENT, cx, kSmallY, kSmallSize, PowerMeter.CENTRE, muted);
            int glowColour = !sideA ? regenC : PowerColour.zoneColour(look, mag > Theme.POWER_M_ZONE_TOP ? 2 : mag > Theme.POWER_M_ZONE_WARN ? 1 : 0, night);
            if (look.labels) {
                String name = mag < Theme.POWER_ZERO_SHARE ? Theme.POWER_M_READY : !sideA ? Theme.POWER_M_CHARGE_WORD : mag > Theme.POWER_M_ZONE_TOP ? Theme.POWER_M_POWER_WORD
                        : mag > Theme.POWER_M_ZONE_HIGH ? Theme.POWER_METER_POWER_TEXT : Theme.POWER_M_ECO_WORD;
                int c = mag < Theme.POWER_ZERO_SHARE ? muted : !sideA ? regenC : PowerColour.zoneColour(look, mag > Theme.POWER_M_ZONE_WARN ? 1 : 0, night);
                text(name, cx, kFigureY, kFigureSize, PowerMeter.CENTRE, c);
            }
            glow(px(cx, kR, deg), py(cy, kR, deg), kGlowR, glowColour);
        }

        /* ------------------------------------------------------------ 10 Vertical bar */

        /** g: x, w, y0, y1, slab pad, slab radius, slab alpha, line alpha, zero overhang, mark gap, mark major len, minor len, label gap, label size, pointer len, half, glow r, cap size, top y, bottom y, radius cap, mark w. */
        void vertical() {
            Slots g = new Slots(Theme.POWER_M_VERTICAL);
            double kX = g.next();
            double kW = g.next();
            double kY0 = g.next();
            double kY1 = g.next();
            double kSlabPad = g.next();
            double kSlabRadius = g.next();
            double kSlabAlpha = g.next();
            double kLineAlpha = g.next();
            double kZeroOverhang = g.next();
            double kMarkGap = g.next();
            double kMarkMajorLen = g.next();
            double kMinorLen = g.next();
            double kLabelGap = g.next();
            double kLabelSize = g.next();
            double kPointerLen = g.next();
            double kHalf = g.next();
            double kGlowR = g.next();
            double kCapSize = g.next();
            double kTopY = g.next();
            double kBottomY = g.next();
            double kRadiusCap = g.next();
            double kMarkW = g.next();
            double x = kX;
            double bw = kW;
            double y0 = kY0;
            double y1 = kY1;
            double len = y1 - y0;
            double yz = y1 - len * zt;
            double yt = y1 - len * t;
            rect(x - kSlabPad, y0 - kSlabPad, bw + 2 * kSlabPad, len + 2 * kSlabPad, kSlabRadius, vis(alpha(ink, kSlabAlpha), PowerColour.PANEL));
            part(PowerMeter.PART_GLASS);
            frame(x - kSlabPad, y0 - kSlabPad, bw + 2 * kSlabPad, len + 2 * kSlabPad, kSlabRadius, 1, vis(alpha(muted, kLineAlpha), PowerColour.MARK));
            part(PowerMeter.PART_GLASS);
            rect(x, y0, bw, len, bw / 2, track);
            part(PowerMeter.PART_EMPTY);
            if (mag > 0) {
                bar(false, yz, yt, x, bw, kRadiusCap, 0, mag, sideA);
            }
            line(x - kZeroOverhang, yz, x + bw + kZeroOverhang, yz, 2, ink);
            if (look.marks) {
                for (int i = 0; i <= Theme.POWER_M_TICKS; i++) {
                    double y = y1 - len * i / Theme.POWER_M_TICKS;
                    line(x + bw + kMarkGap, y, x + bw + (i % 2 == 0 ? kMarkMajorLen : kMinorLen), y, kMarkW, muted);
                    if (look.labels && i % 2 == 0) {
                        text(scale(i / 2), x + bw + kLabelGap, y, kLabelSize, PowerMeter.LEFT, muted);
                    }
                }
            }
            tri(x - kZeroOverhang, yt, x - kPointerLen, yt - kHalf, x - kPointerLen, yt + kHalf, ink);
            if (look.labels && (both || sideA)) {
                text(Theme.POWER_METER_POWER_TEXT, x + bw / 2, kTopY, kCapSize, PowerMeter.CENTRE, accelC);
            }
            if (look.labels && (both || !sideA)) {
                text(Theme.POWER_METER_CHARGE_TEXT, x + bw / 2, kBottomY, kCapSize, PowerMeter.CENTRE, regenC);
            }
            glow(x + bw / 2, yt, kGlowR);
        }

        /* ------------------------------------------------------------ 11 Twin dials */

        /** g: a0, a1, cy, r, w, tick r0, tick r1, tick w major, minor, label dy, label size, needle len, tail, w, hub r, dot r, glow r, regen cx, power cx. */
        void twin() {
            Slots g = new Slots(Theme.POWER_M_TWIN);
            double kA0 = g.next();
            double kA1 = g.next();
            double kCy = g.next();
            double kR = g.next();
            double kW = g.next();
            double kTickR0 = g.next();
            double kTickR1 = g.next();
            double kTickWMajor = g.next();
            double kMinor = g.next();
            double kLabelDy = g.next();
            double kLabelSize = g.next();
            double kNeedleLen = g.next();
            double kTail = g.next();
            double kW13 = g.next();
            double kHubR = g.next();
            double kDotR = g.next();
            double kGlowR = g.next();
            double kRegenCx = g.next();
            double kPowerCx = g.next();
            for (int side = 0; side < 2; side++) {
                boolean acc = side == 1;
                if (!both && acc != sideA) {
                    continue;
                }
                double cx = !both ? Theme.POWER_M_TWIN_ONE_CX : acc ? kPowerCx : kRegenCx;
                double v = acc ? a : rg;
                arc(cx, kCy, kR, kA0, kA1, kW, track, false);
                part(PowerMeter.PART_EMPTY);
                run(cx, kCy, kR, kW, kA0, ang(kA0, kA1, v), 0, v, acc, false);
                if (look.marks) {
                    for (int i = 0; i <= Theme.POWER_M_TICKS / 2; i++) {
                        tick(cx, kCy, kTickR0, kTickR1, ang(kA0, kA1, i / (double) (Theme.POWER_M_TICKS / 2)),
                                i % 2 == 0 ? kTickWMajor : kMinor, muted);
                    }
                }
                if (look.labels) {
                    text(acc ? Theme.POWER_M_POWER_LABEL : Theme.POWER_M_REGEN_LABEL, cx, kCy + kLabelDy, kLabelSize, PowerMeter.CENTRE, acc ? accelC : regenC);
                }
                double deg = ang(kA0, kA1, v);
                needle(cx, kCy, kNeedleLen, kTail, deg, kW13, kHubR, kDotR, ink);
                if (acc) {
                    glow(px(cx, kR, deg), py(kCy, kR, deg), kGlowR);
                }
            }
        }

        /* ------------------------------------------------------------ 12 Digital + needle */

        /** g: cx, cy, a0, a1, r, w, tick r0 even, r0 odd, r1, tick w, needle len, w, hub r, dot r, glow r, figure x, figure y, figure size, word y, word size, bar x, bar y, bar w, bar h. */
        void digital() {
            Slots g = new Slots(Theme.POWER_M_DIGITAL);
            double kCx = g.next();
            double kCy = g.next();
            double kA0 = g.next();
            double kA1 = g.next();
            double kR = g.next();
            double kW = g.next();
            double kTickR0Even = g.next();
            double kR0Odd = g.next();
            double kR1 = g.next();
            double kTickW = g.next();
            double kNeedleLen = g.next();
            double kW11 = g.next();
            double kHubR = g.next();
            double kDotR = g.next();
            double kGlowR = g.next();
            double kFigureX = g.next();
            double kFigureY = g.next();
            double kFigureSize = g.next();
            double kWordY = g.next();
            double kWordSize = g.next();
            double kBarX = g.next();
            double kBarY = g.next();
            double kBarW = g.next();
            double kBarH = g.next();
            double cx = kCx;
            double cy = kCy;
            arc(cx, cy, kR, kA0, kA1, kW, track, false);
            part(PowerMeter.PART_EMPTY);
            fillMid(cx, cy, kR, kW, kA0, kA1, false);
            if (look.marks) {
                for (int i = 0; i <= Theme.POWER_M_TICKS; i++) {
                    tick(cx, cy, i % 2 == 0 ? kTickR0Even : kR0Odd, kR1, ang(kA0, kA1, i / (double) Theme.POWER_M_TICKS), kTickW, muted);
                }
            }
            double deg = ang(kA0, kA1, t);
            needle(cx, cy, kNeedleLen, 0, deg, kW11, kHubR, kDotR, ink);
            int c = mag < Theme.POWER_ZERO_SHARE ? muted : tip();
            text(figure(), kFigureX, kFigureY, kFigureSize, PowerMeter.CENTRE, c);
            if (look.labels) {
                text(word() + (mag < Theme.POWER_ZERO_SHARE ? "" : Theme.POWER_M_PERCENT_WORD), kFigureX, kWordY, kWordSize, PowerMeter.CENTRE, c);
            }
            rect(kBarX, kBarY, kBarW, kBarH, kBarH / 2, track);
            part(PowerMeter.PART_EMPTY);
            if (mag > 0) {
                bar(true, kBarX + kBarW * zt, kBarX + kBarW * t, kBarY, kBarH, kBarH / 2, 0, mag, sideA);
            }
            glow(px(cx, kR, deg), py(cy, kR, deg), kGlowR);
        }

        /* ------------------------------------------------------------ 13 Minimal arc */

        /** g: cx, cy, a0, a1, r, track w, fill w, zero r0, r1, zero w, marker r, inner r, glow r, figure size, figure y, label y, label size. */
        void minimal() {
            Slots g = new Slots(Theme.POWER_M_MINIMAL);
            double kCx = g.next();
            double kCy = g.next();
            double kA0 = g.next();
            double kA1 = g.next();
            double kR = g.next();
            double kTrackW = g.next();
            double kFillW = g.next();
            double kZeroR0 = g.next();
            double kR1 = g.next();
            double kZeroW = g.next();
            double kMarkerR = g.next();
            double kInnerR = g.next();
            double kGlowR = g.next();
            double kFigureSize = g.next();
            double kFigureY = g.next();
            double kLabelY = g.next();
            double kLabelSize = g.next();
            double cx = kCx;
            double cy = kCy;
            arc(cx, cy, kR, kA0, kA1, kTrackW, track, true);
            part(PowerMeter.PART_EMPTY);
            fillMid(cx, cy, kR, kFillW, kA0, kA1, true);
            if (look.marks) {
                tick(cx, cy, kZeroR0, kR1, ang(kA0, kA1, zt), kZeroW, muted);
            }
            double deg = ang(kA0, kA1, t);
            double qx = px(cx, kR, deg);
            double qy = py(cy, kR, deg);
            dot(qx, qy, kMarkerR, tip());
            if (mag >= Theme.POWER_ZERO_SHARE) {
                fill();
            }
            dot(qx, qy, kInnerR, bg);
            part(PowerMeter.PART_CUT);
            text(figure(), cx, kFigureY, kFigureSize, PowerMeter.CENTRE, figureInk());
            if (look.labels && mag >= Theme.POWER_ZERO_SHARE) {
                text(sideA ? Theme.POWER_METER_POWER_TEXT : Theme.POWER_METER_CHARGE_TEXT, cx, kLabelY, kLabelSize, PowerMeter.CENTRE, sideA ? accelC : regenC);
            }
            glow(qx, qy, kGlowR);
        }

        /* ------------------------------------------------------------ 14 Segmented arc */

        /** g: cx, cy, a0, a1, r, w, segments, trim deg, zero r0, r1, zero w, figure size, figure y, word y, word size, glow r. */
        void segmented() {
            Slots g = new Slots(Theme.POWER_M_SEGMENTED);
            double kCx = g.next();
            double kCy = g.next();
            double kA0 = g.next();
            double kA1 = g.next();
            double kR = g.next();
            double kW = g.next();
            double kSegments = g.next();
            double kTrimDeg = g.next();
            double kZeroR0 = g.next();
            double kR1 = g.next();
            double kZeroW = g.next();
            double kFigureSize = g.next();
            double kFigureY = g.next();
            double kWordY = g.next();
            double kWordSize = g.next();
            double kGlowR = g.next();
            double cx = kCx;
            double cy = kCy;
            int n = (int) kSegments;
            double step = (kA1 - kA0) / n;
            int last = -1;
            double lo = Math.min(zt, t);
            double hi = Math.max(zt, t);
            for (int i = 0; i < n; i++) {
                double tc = (i + Theme.POWER_M_ZERO_AT) / n;
                boolean on = (!both || i != n / 2) && mag > Theme.POWER_ZERO_SHARE && tc >= lo && tc <= hi;
                if (on) {
                    last = i;
                }
                if (on) {
                    // D25a: a lit cell is coloured as the solid arc is, running along the scale inside the cell too; the trim is the only gap
                    double u0 = i / (double) n;
                    double u1 = (i + 1) / (double) n;
                    boolean side = both ? tc >= Theme.POWER_M_ZERO_AT : sideA;
                    run(cx, cy, kR, kW, kA0 + step * i + kTrimDeg, kA0 + step * (i + 1) - kTrimDeg, both ? Math.abs(u0 - Theme.POWER_M_ZERO_AT) * 2 : u0, both ? Math.abs(u1 - Theme.POWER_M_ZERO_AT) * 2 : u1, side, false);
                } else {
                    arc(cx, cy, kR, kA0 + step * i + kTrimDeg, kA0 + step * (i + 1) - kTrimDeg, kW, track, false);
                    part(PowerMeter.PART_EMPTY);
                }
            }
            if (both) {
                tick(cx, cy, kZeroR0, kR1, 0, kZeroW, ink);
            }
            text(figure(), cx, kFigureY, kFigureSize, PowerMeter.CENTRE, figureInk() == ink ? tip() : muted);
            if (look.labels) {
                text(word(), cx, kWordY, kWordSize, PowerMeter.CENTRE, muted);
            }
            if (last >= 0 && sideA) {
                double deg = kA0 + step * (last + Theme.POWER_M_ZERO_AT);
                glow(px(cx, kR, deg), py(cy, kR, deg), kGlowR);
            }
        }

        /* ------------------------------------------------------------ 15 Shift-light strip */

        /** g: lights, x0, gap, y, r, halo r, halo alpha, warn from, danger from, tick y0, y1, tick w, label y, label size, side y, side size, side x l, side x r, glow r. */
        void shift() {
            Slots g = new Slots(Theme.POWER_M_SHIFT);
            double kLights = g.next();
            double kX0 = g.next();
            double kGap = g.next();
            double kY = g.next();
            double kR = g.next();
            double kHaloR = g.next();
            double kHaloAlpha = g.next();
            double kWarnFrom = g.next();
            double kDangerFrom = g.next();
            double kTickY0 = g.next();
            double kY1 = g.next();
            double kTickW = g.next();
            double kLabelY = g.next();
            double kLabelSize = g.next();
            double kSideY = g.next();
            double kSideSize = g.next();
            double kSideXL = g.next();
            double kSideXR = g.next();
            double kGlowR = g.next();
            int n = (int) kLights;
            int mid = both ? n / 2 : -1;
            double lo = Math.min(zt, t);
            double hi = Math.max(zt, t);
            int lead = -1;
            for (int i = 0; i < n; i++) {
                double tc = i / (double) (n - 1);
                double x = kX0 + kGap * i;
                boolean on = i == mid || (mag > Theme.POWER_ZERO_SHARE && tc >= lo - Theme.POWER_M_EPS && tc <= hi + Theme.POWER_M_EPS);
                int c;
                if (i == mid) {
                    c = mag < Theme.POWER_ZERO_SHARE ? ink : muted;
                } else if (i < mid || !sideA) {
                    c = at(tc);
                } else {
                    c = PowerColour.zoneColour(look, i >= (both ? kDangerFrom : Theme.POWER_M_SHIFT_ONE_DANGER) ? 2 : i >= (both ? kWarnFrom : Theme.POWER_M_SHIFT_ONE_WARN) ? 1 : 0, night);
                }
                dot(x, kY, kR, on ? c : track);
                part(i == mid ? PowerMeter.PART_MARK : on ? PowerMeter.PART_FILL : PowerMeter.PART_EMPTY);
                if (on && i != mid) {
                    dot(x, kY, kHaloR, alpha(c, kHaloAlpha));
                    part(PowerMeter.PART_SOFT);
                    if (i > mid && sideA) {
                        lead = i;
                    }
                }
            }
            if (look.marks) {
                for (int k = 0; k <= Theme.POWER_M_TICKS / 2; k++) {
                    double x = kX0 + kGap * (n - 1) * k / (Theme.POWER_M_TICKS / 2);
                    line(x, kTickY0, x, kY1, kTickW, muted);
                    if (look.labels) {
                        text(scale(k), x, kLabelY, kLabelSize, PowerMeter.CENTRE, muted);
                    }
                }
            }
            sides(kSideXL, kSideXR, kSideY, kSideSize);
            if (lead >= 0) {
                glow(kX0 + kGap * lead, kY, kGlowR);
            }
        }

        /* ------------------------------------------------------------ 16 Split circle */

        /** g: cx, cy, r, w, gap deg, tick r offset, tick major len, minor len, marker r, marker inner r, label r, label size, cut r in, cut r out, cut w, figure size, figure y, word y, word size, glow r. */
        void split() {
            Slots g = new Slots(Theme.POWER_M_SPLIT);
            double kCx = g.next();
            double kCy = g.next();
            double kR = g.next();
            double kW = g.next();
            double kGapDeg = g.next();
            double kTickROffset = g.next();
            double kTickMajorLen = g.next();
            double kMinorLen = g.next();
            double kMarkerR = g.next();
            double kMarkerInnerR = g.next();
            double kLabelR = g.next();
            double kLabelSize = g.next();
            double kCutRIn = g.next();
            double kCutROut = g.next();
            double kCutW = g.next();
            double kFigureSize = g.next();
            double kFigureY = g.next();
            double kWordY = g.next();
            double kWordSize = g.next();
            double kGlowR = g.next();
            double cx = kCx;
            double cy = kCy;
            double halfLen = Theme.POWER_M_HALF_TURN - 2 * kGapDeg;
            boolean lr = look.cut == PowerBar.CUT_LR;
            double glowDeg = 0;
            for (int side = 0; side < 2; side++) {
                boolean acc = side == 0;
                if (!both && acc != sideA) {
                    continue;
                }
                double v = acc ? a : rg;
                double st;
                double dir;
                if (!both) {
                    st = Theme.POWER_M_HALF_TURN + kGapDeg;
                    dir = 1;
                } else if (lr) {
                    st = acc ? Theme.POWER_M_HALF_TURN - kGapDeg : Theme.POWER_M_HALF_TURN + kGapDeg;
                    dir = acc ? -1 : 1;
                } else {
                    st = acc ? Theme.POWER_M_QUARTER_3 + kGapDeg : Theme.POWER_M_QUARTER_3 - kGapDeg;
                    dir = acc ? 1 : -1;
                }
                double len = both ? halfLen : Theme.POWER_M_FULL_TURN - 2 * kGapDeg;
                double end = st + dir * len;
                glowDeg = st + dir * len * v;
                arc(cx, cy, kR, st, end, kW, track, false);
                part(PowerMeter.PART_EMPTY);
                run(cx, cy, kR, kW, st, st + dir * len * v, 0, v, acc, false);
                if (look.marks) {
                    for (int i = 0; i <= Theme.POWER_M_TICKS / 2; i++) {
                        tick(cx, cy, kR + kTickROffset, kR + (i % 2 == 0 ? kTickMajorLen : kMinorLen), st + dir * len * i / (Theme.POWER_M_TICKS / 2), i % 2 == 0 ? Theme.POWER_M_TICK_W : Theme.POWER_M_TICK_W / 2, muted);
                    }
                }
                if (v > Theme.POWER_M_MARKER_MIN) {
                    double deg = st + dir * len * v;
                    dot(px(cx, kR, deg), py(cy, kR, deg), kMarkerR, ink);
                    dot(px(cx, kR, deg), py(cy, kR, deg), kMarkerInnerR, bg);
                    part(PowerMeter.PART_CUT);
                }
                if (look.labels && both) {
                    double mid = st + dir * len / 2;
                    text(acc ? Theme.POWER_METER_POWER_TEXT : Theme.POWER_METER_CHARGE_TEXT, px(cx, kLabelR, mid), py(cy, kLabelR, mid), kLabelSize, PowerMeter.CENTRE, acc ? accelC : regenC);
                }
            }
            double[] cuts = lr ? new double[] {0, Theme.POWER_M_HALF_TURN} : new double[] {Theme.POWER_M_QUARTER, Theme.POWER_M_QUARTER_3};
            for (double deg : cuts) {
                if (both) {
                    tick(cx, cy, kCutRIn, kCutROut, deg, kCutW, ink);
                }
            }
            text(figure(), cx, kFigureY, kFigureSize, PowerMeter.CENTRE, figureInk());
            if (look.labels) {
                text(word(), cx, kWordY, kWordSize, PowerMeter.CENTRE, muted);
            }
            if (sideA && a > Theme.POWER_M_MARKER_MIN) {
                glow(px(cx, kR, glowDeg), py(cy, kR, glowDeg), kGlowR);
            }
        }

        /* ------------------------------------------------------------ 17 Eco arc */

        /** g: cx, cy, a0, a1, r, w, eco from, eco to, soft w1, soft w2, soft alpha, zone y, zone size, figure y, figure size, glow r. */
        void eco() {
            Slots g = new Slots(Theme.POWER_M_ECO);
            double kCx = g.next();
            double kCy = g.next();
            double kA0 = g.next();
            double kA1 = g.next();
            double kR = g.next();
            double kW = g.next();
            double kEcoFrom = g.next();
            double kEcoTo = g.next();
            double kSoftW1 = g.next();
            double kSoftW2 = g.next();
            double kSoftAlpha = g.next();
            double kZoneY = g.next();
            double kZoneSize = g.next();
            double kFigureY = g.next();
            double kFigureSize = g.next();
            double kGlowR = g.next();
            double cx = kCx;
            double cy = kCy;
            arc(cx, cy, kR, kA0, kA1, kW, track, false);
            part(PowerMeter.PART_EMPTY);
            if (both || sideA) {
                double e0 = ang(kA0, kA1, both ? kEcoFrom : 0);
                double e1 = ang(kA0, kA1, both ? kEcoTo : Theme.POWER_M_ECO_LIMIT);
                arc(cx, cy, kR, e0, e1, kSoftW1, vis(alpha(Theme.POWER_M_ECO_GREEN, kSoftAlpha), PowerColour.ZONE), false);
                part(PowerMeter.PART_SOFT);
                arc(cx, cy, kR, e0, e1, kSoftW2, vis(alpha(Theme.POWER_M_ECO_GREEN, kSoftAlpha), PowerColour.ZONE), false);
                part(PowerMeter.PART_SOFT);
            }
            fillMid(cx, cy, kR, kW, kA0, kA1, false);
            String zone;
            if (mag < Theme.POWER_ZERO_SHARE) {
                zone = Theme.POWER_M_READY;
            } else if (!sideA) {
                zone = Theme.POWER_M_CHARGE_WORD;
            } else if (mag <= Theme.POWER_M_ECO_LIMIT) {
                zone = Theme.POWER_M_ECO_WORD;
            } else if (mag <= Theme.POWER_M_ECO_MAX) {
                zone = Theme.POWER_M_POWER_WORD;
            } else {
                zone = Theme.POWER_M_MAX_WORD;
            }
            text(figure() + Theme.POWER_M_PERCENT, cx, kFigureY, kFigureSize, PowerMeter.CENTRE, figureInk());
            if (look.labels) {
                int zoneInk = mag < Theme.POWER_ZERO_SHARE ? muted : !sideA ? regenC : mag <= Theme.POWER_M_ECO_LIMIT ? Theme.POWER_M_ECO_GREEN
                        : PowerColour.zoneColour(look, mag <= Theme.POWER_M_ECO_MAX ? 1 : 2, night);
                text(zone, cx, kZoneY, kZoneSize, PowerMeter.CENTRE, zoneInk);
            }
            double deg = ang(kA0, kA1, t);
            glow(px(cx, kR, deg), py(cy, kR, deg), kGlowR);
        }

        /* ------------------------------------------------------------ 18 Ruler */

        /** g: x0, w, y0, h, slab pad, slab radius, slab alpha, line alpha, tick count, tick gap, major len, minor len, label dy, label size, zero overhang, flag half, flag len, flag gap, glow r, side y, side size, major every, label every, ruler radius, label inset. */
        void ruler() {
            Slots g = new Slots(Theme.POWER_M_RULER);
            double kX0 = g.next();
            double kW = g.next();
            double kY0 = g.next();
            double kH = g.next();
            double kSlabPad = g.next();
            double kSlabRadius = g.next();
            double kSlabAlpha = g.next();
            double kLineAlpha = g.next();
            double kTickCount = g.next();
            double kTickGap = g.next();
            double kMajorLen = g.next();
            double kMinorLen = g.next();
            double kLabelDy = g.next();
            double kLabelSize = g.next();
            double kZeroOverhang = g.next();
            double kFlagHalf = g.next();
            double kFlagLen = g.next();
            double kFlagGap = g.next();
            double kGlowR = g.next();
            double kSideY = g.next();
            double kSideSize = g.next();
            double kMajorEvery = g.next();
            double kLabelEvery = g.next();
            double kRulerRadius = g.next();
            double kLabelInset = g.next();
            double x0 = kX0;
            double rw = kW;
            double y0 = kY0;
            double rh = kH;
            int n = (int) kTickCount;
            rect(x0 - kSlabPad, y0 - kSlabPad, rw + 2 * kSlabPad, rh + 2 * kSlabPad, kSlabRadius, vis(alpha(ink, kSlabAlpha), PowerColour.PANEL));
            part(PowerMeter.PART_GLASS);
            frame(x0 - kSlabPad, y0 - kSlabPad, rw + 2 * kSlabPad, rh + 2 * kSlabPad, kSlabRadius, 1, vis(alpha(muted, kLineAlpha), PowerColour.MARK));
            part(PowerMeter.PART_GLASS);
            rect(x0, y0, rw, rh, kRulerRadius, track);
            part(PowerMeter.PART_EMPTY);
            if (mag > 0) {
                bar(true, x0 + rw * zt, x0 + rw * t, y0, rh, kRulerRadius, 0, mag, sideA);
            }
            if (look.marks) {
                for (int i = 0; i <= n; i++) {
                    double x = x0 + rw * i / n;
                    boolean major = i % (int) kMajorEvery == 0;
                    line(x, y0 + rh + kTickGap, x, y0 + rh + (major ? kMajorLen : kMinorLen), major ? Theme.POWER_M_TICK_W : 1, muted);
                    if (look.labels && i % (int) kLabelEvery == 0) {
                        text(Integer.toString(both ? Math.abs(i - n / 2) * Theme.PERCENT / (n / 2) : i * Theme.PERCENT / n), x, y0 + rh + kLabelDy, kLabelSize, PowerMeter.CENTRE, muted);
                    }
                }
            }
            if (both) {
                line(x0 + rw * zt, y0 - kZeroOverhang, x0 + rw * zt, y0 + rh + kZeroOverhang, 2, ink);
            }
            double px = x0 + rw * t;
            tri(px, y0 - kFlagGap, px - kFlagHalf, y0 - kFlagLen, px + kFlagHalf, y0 - kFlagLen, ink);
            sides(x0 + kLabelInset, x0 + rw - kLabelInset, kSideY, kSideSize);
            glow(px, y0 + rh / 2, kGlowR);
        }

        /* ------------------------------------------------------------ 19 Concentric rings */

        /** g: cx, cy, a0, a1, outer r, inner r, w, tick gap, tick len, end dot overhang, end dot inner, glow factor, side y, side size, pwr x, chg x, figure size, figure y, word y, word size. */
        void rings() {
            Slots g = new Slots(Theme.POWER_M_RINGS);
            double kCx = g.next();
            double kCy = g.next();
            double kA0 = g.next();
            double kA1 = g.next();
            double kOuterR = g.next();
            double kInnerR = g.next();
            double kW = g.next();
            double kTickGap = g.next();
            double kTickLen = g.next();
            double kEndDotOverhang = g.next();
            double kEndDotInner = g.next();
            double kGlowFactor = g.next();
            double kSideY = g.next();
            double kSideSize = g.next();
            double kPwrX = g.next();
            double kChgX = g.next();
            double kFigureSize = g.next();
            double kFigureY = g.next();
            double kWordY = g.next();
            double kWordSize = g.next();
            double cx = kCx;
            double cy = kCy;
            for (int side = 0; side < 2; side++) {
                boolean acc = side == 0;
                if (!both && acc != sideA) {
                    continue;
                }
                double r = !both ? Theme.POWER_M_RINGS_ONE_R : acc ? kOuterR : kInnerR;
                double rw = both ? kW : Theme.POWER_M_RINGS_ONE_W;
                double v = acc ? a : rg;
                arc(cx, cy, r, kA0, kA1, rw, track, false);
                part(PowerMeter.PART_EMPTY);
                run(cx, cy, r, rw, kA0, ang(kA0, kA1, v), 0, v, acc, false);
                if (look.marks) {
                    for (int i = 0; i <= Theme.POWER_M_TICKS / 2; i++) {
                        tick(cx, cy, r - rw / 2 - kTickGap, r - rw / 2 - kTickGap + kTickLen, ang(kA0, kA1, i / (double) (Theme.POWER_M_TICKS / 2)),
                                i % 2 == 0 ? Theme.POWER_M_TICK_W : 1, muted);
                    }
                }
                if (v > Theme.POWER_M_MARKER_MIN) {
                    double deg = ang(kA0, kA1, v);
                    dot(px(cx, r, deg), py(cy, r, deg), rw / 2 + kEndDotOverhang, ink);
                    dot(px(cx, r, deg), py(cy, r, deg), rw / 2 - kEndDotInner, colAt(acc, v));
                    fill();
                }
            }
            sides(kChgX, kPwrX, kSideY, kSideSize);
            text(figure(), cx, kFigureY, kFigureSize, PowerMeter.CENTRE, figureInk());
            if (look.labels) {
                text(word(), cx, kWordY, kWordSize, PowerMeter.CENTRE, muted);
            }
            if (sideA) {
                double deg = ang(kA0, kA1, a);
                glow(px(cx, both ? kOuterR : Theme.POWER_M_RINGS_ONE_R, deg), py(cy, both ? kOuterR : Theme.POWER_M_RINGS_ONE_R, deg), (both ? kW : Theme.POWER_M_RINGS_ONE_W) * kGlowFactor);
            }
        }

        /* ------------------------------------------------------------ 20 Dot-matrix arc */

        /** g: cx, cy, a0, a1, rows, row r0, row step, dot r0, dot step, dot spacing, lead grow, line r0, r1, line w, line alpha, figure size, figure y, word y, word size, glow r. */
        void matrix() {
            Slots g = new Slots(Theme.POWER_M_MATRIX);
            double kCx = g.next();
            double kCy = g.next();
            double kA0 = g.next();
            double kA1 = g.next();
            double kRows = g.next();
            double kRowR0 = g.next();
            double kRowStep = g.next();
            double kDotR0 = g.next();
            double kDotStep = g.next();
            double kDotSpacing = g.next();
            double kLeadGrow = g.next();
            double kLineR0 = g.next();
            double kR1 = g.next();
            double kLineW = g.next();
            double kLineAlpha = g.next();
            double kFigureSize = g.next();
            double kFigureY = g.next();
            double kWordY = g.next();
            double kWordSize = g.next();
            double kGlowR = g.next();
            double cx = kCx;
            double cy = kCy;
            double lo = Math.min(zt, t);
            double hi = Math.max(zt, t);
            double lead = -1;
            for (int row = 0; row < (int) kRows; row++) {
                double r = kRowR0 - kRowStep * row;
                double dr = kDotR0 - kDotStep * row;
                int cols = (int) Math.round(r * Math.toRadians(kA1 - kA0) / kDotSpacing);
                for (int j = 0; j < cols; j++) {
                    double tc = (j + Theme.POWER_M_ZERO_AT) / cols;
                    boolean on = mag > Theme.POWER_ZERO_SHARE && tc >= lo - Theme.POWER_M_EPS && tc <= hi + Theme.POWER_M_EPS && (!both || Math.abs(tc - Theme.POWER_M_ZERO_AT) >= Theme.POWER_M_ZERO_AT / cols * Theme.POWER_M_CENTRE_GAP);
                    boolean isLead = on && Math.abs(tc - t) < Theme.POWER_M_LEAD / cols;
                    if (on && row == 0) {
                        lead = Math.max(lead, tc);
                    }
                    double deg = ang(kA0, kA1, tc);
                    dot(px(cx, r, deg), py(cy, r, deg), dr * (isLead ? kLeadGrow : 1), on ? at(tc) : track);
                    part(on ? PowerMeter.PART_FILL : PowerMeter.PART_EMPTY);
                }
            }
            if (both) {
                tick(cx, cy, kLineR0, kR1, 0, kLineW, vis(alpha(ink, kLineAlpha), PowerColour.MARK));
            }
            text(figure(), cx, kFigureY, kFigureSize, PowerMeter.CENTRE, figureInk());
            if (look.labels) {
                text(word(), cx, kWordY, kWordSize, PowerMeter.CENTRE, muted);
            }
            if (lead >= 0 && sideA) {
                double deg = ang(kA0, kA1, lead);
                glow(px(cx, kRowR0, deg), py(cy, kRowR0, deg), kGlowR);
            }
        }

        /* ------------------------------------------------------------ 21 Aviation tape */

        /** g: pointer y, tape per unit, fade in, fade out, label x (right edge), label size, major tick x0, minor tick x0, tick x1, major w, minor w, strip x, strip w, zero x0, zero x1, zero w, pointer tip x, pointer base x, pointer half, figure x, figure size, word x, word dy, word size, glow r, compact x shift. */
        void tape() {
            Slots g = new Slots(Theme.POWER_M_TAPE);
            double kPointerY = g.next();
            double kTapePerUnit = g.next();
            double kFadeIn = g.next();
            double kFadeOut = g.next();
            double kLabelX = g.next();
            double kLabelSize = g.next();
            double kMajorX0 = g.next();
            double kMinorX0 = g.next();
            double kTickX1 = g.next();
            double kMajorW = g.next();
            double kMinorW = g.next();
            double kStripX = g.next();
            double kStripW = g.next();
            double kZeroX0 = g.next();
            double kZeroX1 = g.next();
            double kZeroW = g.next();
            double kTipX = g.next();
            double kBaseX = g.next();
            double kHalf = g.next();
            double kFigureX = g.next();
            double kFigureSize = g.next();
            double kWordX = g.next();
            double kWordDy = g.next();
            double kWordSize = g.next();
            double kGlowR = g.next();
            double kCompact = g.next();
            double yc = kPointerY;
            double sv = both ? sideA ? a : -rg : mag;
            boolean numerals = tapeNumerals(kLabelSize, kTapePerUnit, X(kLabelX));
            double sh = numerals ? 0 : kCompact;
            // the figure and the word first: they win any overlap with a numeral
            boldText(figure(), kFigureX + sh, yc, kFigureSize, PowerMeter.LEFT, figureInk());
            if (look.labels) {
                text(tapeWord(), kWordX + sh, yc + kWordDy, kWordSize, PowerMeter.LEFT, muted);
            }
            double yZero = yc + sv * kTapePerUnit;
            strip(yc, kTapePerUnit, sv, kFadeIn, kFadeOut, kStripX + sh, kStripW);
            if (look.marks) {
                int steps = tapeSteps();
                boolean minors = tapeMinors(kTapePerUnit);
                for (int i = 0; i <= steps; i++) {
                    double y = yc + (sv - tapeValue(i)) * kTapePerUnit;
                    double al = tapeFade(y - yc, kFadeIn, kFadeOut);
                    boolean major = i % Theme.POWER_M_TAPE_MAJOR == 0;
                    if (al <= Theme.POWER_M_TAPE_ALPHA_MIN || !(major || minors)) {
                        continue;
                    }
                    line((major ? kMajorX0 : kMinorX0) + sh, y, kTickX1 + sh, y, major ? kMajorW : kMinorW, alpha(major ? ink : muted, al));
                }
                double zeroAl = tapeFade(yZero - yc, kFadeIn, kFadeOut);
                if (both && zeroAl > Theme.POWER_M_TAPE_ALPHA_MIN) {
                    line(kZeroX0 + sh, yZero, kZeroX1 + sh, yZero, kZeroW, alpha(ink, zeroAl));
                }
                for (int i = 0; numerals && i <= steps; i += Theme.POWER_M_TAPE_MAJOR) {
                    double y = yc + (sv - tapeValue(i)) * kTapePerUnit;
                    double al = tapeFade(y - yc, kFadeIn, kFadeOut);
                    if (al > Theme.POWER_M_TAPE_ALPHA_MIN) {
                        boldText(tapeLabel(i), kLabelX, y, kLabelSize, PowerMeter.RIGHT, alpha(ink, al));
                    }
                }
            }
            tri(kTipX + sh, yc, kBaseX + sh, yc - kHalf, kBaseX + sh, yc + kHalf, tip());
            glow(kTipX + sh, yc, kGlowR);
        }

        /* ------------------------------------------------------------ 26 Tape ladder */

        /** g: pointer y, tape per unit, fade in, fade out, label x (right edge), label size, major x0, minor x0, tick x1, lit major x0, lit minor x0, lit x1, major w, minor w, lit major w, lit minor w, head x0, head x1, head w, zero x0, zero x1, zero w, pointer tip x, pointer base x, pointer half, figure x, figure size, word x, word dy, word size, glow r, compact x shift. */
        void ladder() {
            Slots g = new Slots(Theme.POWER_M_LADDER);
            double kPointerY = g.next();
            double kTapePerUnit = g.next();
            double kFadeIn = g.next();
            double kFadeOut = g.next();
            double kLabelX = g.next();
            double kLabelSize = g.next();
            double kMajorX0 = g.next();
            double kMinorX0 = g.next();
            double kTickX1 = g.next();
            double kLitMajorX0 = g.next();
            double kLitMinorX0 = g.next();
            double kLitX1 = g.next();
            double kMajorW = g.next();
            double kMinorW = g.next();
            double kLitMajorW = g.next();
            double kLitMinorW = g.next();
            double kHeadX0 = g.next();
            double kHeadX1 = g.next();
            double kHeadW = g.next();
            double kZeroX0 = g.next();
            double kZeroX1 = g.next();
            double kZeroW = g.next();
            double kTipX = g.next();
            double kBaseX = g.next();
            double kHalf = g.next();
            double kFigureX = g.next();
            double kFigureSize = g.next();
            double kWordX = g.next();
            double kWordDy = g.next();
            double kWordSize = g.next();
            double kGlowR = g.next();
            double kCompact = g.next();
            double yc = kPointerY;
            double sv = both ? sideA ? a : -rg : mag;
            boolean numerals = tapeNumerals(kLabelSize, kTapePerUnit, X(kLabelX));
            double sh = numerals ? 0 : kCompact;
            boldText(figure(), kFigureX + sh, yc, kFigureSize, PowerMeter.LEFT, figureInk());
            if (look.labels) {
                text(tapeWord(), kWordX + sh, yc + kWordDy, kWordSize, PowerMeter.LEFT, muted);
            }
            boolean on = mag >= Theme.POWER_ZERO_SHARE;
            if (look.marks) {
                int steps = tapeSteps();
                boolean minors = tapeMinors(kTapePerUnit);
                for (int i = 0; i <= steps; i++) {
                    double v = tapeValue(i);
                    double y = yc + (sv - v) * kTapePerUnit;
                    double al = tapeFade(y - yc, kFadeIn, kFadeOut);
                    boolean major = i % Theme.POWER_M_TAPE_MAJOR == 0;
                    if (al <= Theme.POWER_M_TAPE_ALPHA_MIN || !(major || minors)) {
                        continue;
                    }
                    // the ticks between zero and the value are lit: longer, bolder, in the colour of their own level
                    boolean lit = on && (sv > 0 ? v > Theme.POWER_M_EPS && v <= sv + Theme.POWER_M_EPS : v < -Theme.POWER_M_EPS && v >= sv - Theme.POWER_M_EPS);
                    if (lit) {
                        line((major ? kLitMajorX0 : kLitMinorX0) + sh, y, kLitX1 + sh, y, major ? kLitMajorW : kLitMinorW, alpha(tapeColour(v), al));
                        fill();
                    } else {
                        line((major ? kMajorX0 : kMinorX0) + sh, y, kTickX1 + sh, y, major ? kMajorW : kMinorW, alpha(major ? ink : muted, al));
                    }
                }
                double yZero = yc + sv * kTapePerUnit;
                double zeroAl = tapeFade(yZero - yc, kFadeIn, kFadeOut);
                if (both && zeroAl > Theme.POWER_M_TAPE_ALPHA_MIN) {
                    line(kZeroX0 + sh, yZero, kZeroX1 + sh, yZero, kZeroW, alpha(ink, zeroAl));
                }
                for (int i = 0; numerals && i <= steps; i += Theme.POWER_M_TAPE_MAJOR) {
                    double y = yc + (sv - tapeValue(i)) * kTapePerUnit;
                    double al = tapeFade(y - yc, kFadeIn, kFadeOut);
                    if (al > Theme.POWER_M_TAPE_ALPHA_MIN) {
                        boldText(tapeLabel(i), kLabelX, y, kLabelSize, PowerMeter.RIGHT, alpha(ink, al));
                    }
                }
            }
            // the head line at the pointer: the lit block always ends at the same place
            line(kHeadX0 + sh, yc, kHeadX1 + sh, yc, kHeadW, tip());
            if (on) {
                fill();
            }
            tri(kTipX + sh, yc, kBaseX + sh, yc - kHalf, kBaseX + sh, yc + kHalf, tip());
            glow(kTipX + sh, yc, kGlowR);
        }

        /* ------------------------------------------------------------ 27 Tape drum */

        /** g: pointer y, tape per unit, fade in, fade out, label x (centre), label size, label max w, strip l x, strip w, strip r x, major l x0, x1, major r x0, x1, minor l x0, x1, minor r x0, x1, zero l x0, x1, zero r x0, x1, caret l tip, base, caret r tip, base, major w, minor w, zero w, caret half, figure x, figure size, word x, word dy, word size, gap ramp, gap pad, glow r, caret min length, figure to caret gap. */
        void drum() {
            Slots g = new Slots(Theme.POWER_M_DRUM);
            double kPointerY = g.next();
            double kTapePerUnit = g.next();
            double kFadeIn = g.next();
            double kFadeOut = g.next();
            double kLabelX = g.next();
            double kLabelSize = g.next();
            double kLabelMaxW = g.next();
            double kStripLX = g.next();
            double kStripW = g.next();
            double kStripRX = g.next();
            double kMajorLX0 = g.next();
            double kMajorLX1 = g.next();
            double kMajorRX0 = g.next();
            double kMajorRX1 = g.next();
            double kMinorLX0 = g.next();
            double kMinorLX1 = g.next();
            double kMinorRX0 = g.next();
            double kMinorRX1 = g.next();
            double kZeroLX0 = g.next();
            double kZeroLX1 = g.next();
            double kZeroRX0 = g.next();
            double kZeroRX1 = g.next();
            double kCaretLTip = g.next();
            double kCaretLBase = g.next();
            double kCaretRTip = g.next();
            double kCaretRBase = g.next();
            double kMajorW = g.next();
            double kMinorW = g.next();
            double kZeroW = g.next();
            double kHalf = g.next();
            double kFigureX = g.next();
            double kFigureSize = g.next();
            double kWordX = g.next();
            double kWordDy = g.next();
            double kWordSize = g.next();
            double kGapRamp = g.next();
            double kGapPad = g.next();
            double kGlowR = g.next();
            double kCaretMin = g.next();
            double kFigureGap = g.next();
            double yc = kPointerY;
            double sv = both ? sideA ? a : -rg : mag;
            double drawn = Math.max(Theme.POWER_METER_MIN_TEXT_PX, kLabelSize * s) * textScale;
            double fitH = (Theme.POWER_METER_ASCENT + Theme.POWER_METER_DESCENT) * drawn;
            boolean numerals = look.labels && look.marks && PowerMeter.textWidth(Theme.POWER_M_TAPE_FIT, (float) drawn) <= kLabelMaxW * s
                    && fitH <= Theme.POWER_M_TAPE_MAJOR * Theme.POWER_M_TAPE_STEP * kTapePerUnit * s;
            // the figure is the widest thing in the middle: it shrinks (to the least text size) to stay between the carets; if even that touches, the carets draw back
            double clear = Math.min(kFigureX - Math.max(kCaretLTip, kCaretLBase), Math.min(kCaretRTip, kCaretRBase) - kFigureX - kFigureGap) * s;
            double perPx = PowerMeter.textWidth(figure(), 1);
            double size = Math.max(Theme.POWER_METER_MIN_TEXT_PX, kFigureSize * s) * textScale;
            if (perPx * size / 2 > clear) {
                size = Math.max(Theme.POWER_METER_MIN_TEXT_PX * textScale, 2 * clear / perPx);
            }
            double back = Math.max(0, perPx * size / 2 - clear) / s;
            int n = out.size();
            boldText(figure(), kFigureX, yc, size / (textScale * s), PowerMeter.CENTRE, figureInk());
            PowerMeter.Op figureOp = out.size() > n ? out.get(n) : null;
            n = out.size();
            if (look.labels) {
                text(tapeWord(), kWordX, yc + kWordDy, kWordSize, PowerMeter.CENTRE, muted);
            }
            PowerMeter.Op wordOp = out.size() > n ? out.get(n) : null;
            strip(yc, kTapePerUnit, sv, kFadeIn, kFadeOut, kStripLX, kStripW, kStripRX, kStripW);
            if (look.marks) {
                int steps = tapeSteps();
                boolean minors = tapeMinors(kTapePerUnit);
                for (int i = 0; i <= steps; i++) {
                    double y = yc + (sv - tapeValue(i)) * kTapePerUnit;
                    double al = tapeFade(y - yc, kFadeIn, kFadeOut);
                    boolean major = i % Theme.POWER_M_TAPE_MAJOR == 0;
                    if (al <= Theme.POWER_M_TAPE_ALPHA_MIN || !(major || minors)) {
                        continue;
                    }
                    int c = alpha(major ? ink : muted, al);
                    line(major ? kMajorLX0 : kMinorLX0, y, major ? kMajorLX1 : kMinorLX1, y, major ? kMajorW : kMinorW, c);
                    line(major ? kMajorRX0 : kMinorRX0, y, major ? kMajorRX1 : kMinorRX1, y, major ? kMajorW : kMinorW, c);
                }
                double yZero = yc + sv * kTapePerUnit;
                double zeroAl = tapeFade(yZero - yc, kFadeIn, kFadeOut);
                if (both && zeroAl > Theme.POWER_M_TAPE_ALPHA_MIN) {
                    line(kZeroLX0, yZero, kZeroLX1, yZero, kZeroW, alpha(ink, zeroAl));
                    line(kZeroRX0, yZero, kZeroRX1, yZero, kZeroW, alpha(ink, zeroAl));
                }
                // the numerals roll through the middle and fade out round the figure and the word
                double gapIn = 0;
                if (figureOp != null) {
                    float[] fb = PowerMeter.textBounds(figureOp);
                    float mid = Y(yc);
                    gapIn = Math.max(mid - fb[1], (wordOp != null ? PowerMeter.textBounds(wordOp)[3] : fb[3]) - mid) / s + fitH / 2 / s + kGapPad;
                }
                for (int i = 0; numerals && i <= steps; i += Theme.POWER_M_TAPE_MAJOR) {
                    double y = yc + (sv - tapeValue(i)) * kTapePerUnit;
                    double al = tapeFade(y - yc, kFadeIn, kFadeOut) * smooth((Math.abs(y - yc) - gapIn) / kGapRamp);
                    if (al > Theme.POWER_M_TAPE_ALPHA_MIN) {
                        boldText(tapeLabel(i), kLabelX, y, kLabelSize, PowerMeter.CENTRE, alpha(ink, al));
                    }
                }
            }
            // two carets point in at the figure; a caret too short to read is not drawn
            if (kCaretLTip - back - kCaretLBase >= kCaretMin) {
                tri(kCaretLTip - back, yc, kCaretLBase, yc - kHalf, kCaretLBase, yc + kHalf, tip());
                tri(kCaretRTip + back, yc, kCaretRBase, yc - kHalf, kCaretRBase, yc + kHalf, tip());
            }
            glow(kCaretLTip - back, yc, kGlowR);
        }

        /* ------------------------------------------------------------ 22 Glow ring */

        /** g: cx, cy, r, a0, a1, hairline w, inner r, inner w, inner alpha, tick r0 gap, major len, minor len, tick w, tick alpha, step deg, k min, k max, w1, w2, w3, a1, a2, a3, flare r, zero r in, zero r out, zero w, zero alpha, figure size, figure y, word y, word size, side y, side size, side x l, side x r, spread numerator. */
        void glowRing() {
            Slots g = new Slots(Theme.POWER_M_GLOWRING);
            double kCx = g.next();
            double kCy = g.next();
            double kR = g.next();
            double kA0 = g.next();
            double kA1 = g.next();
            double kHairlineW = g.next();
            double kInnerR = g.next();
            double kInnerW = g.next();
            double kInnerAlpha = g.next();
            double kTickR0Gap = g.next();
            double kMajorLen = g.next();
            double kMinorLen = g.next();
            double kTickW = g.next();
            double kTickAlpha = g.next();
            double kStepDeg = g.next();
            double kKMin = g.next();
            double kKMax = g.next();
            double kW1 = g.next();
            double kW2 = g.next();
            double kW3 = g.next();
            double kA120 = g.next();
            double kA2 = g.next();
            double kA3 = g.next();
            double kFlareR = g.next();
            double kZeroRIn = g.next();
            double kZeroROut = g.next();
            double kZeroW = g.next();
            double kZeroAlpha = g.next();
            double kFigureSize = g.next();
            double kFigureY = g.next();
            double kWordY = g.next();
            double kWordSize = g.next();
            double kSideY = g.next();
            double kSideSize = g.next();
            double kSideXL = g.next();
            double kSideXR = g.next();
            double kSpreadNumerator = g.next();
            double cx = kCx;
            double cy = kCy;
            double r = kR;
            arc(cx, cy, r, kA0, kA1, kHairlineW, track, true);
            part(PowerMeter.PART_EMPTY);
            arc(cx, cy, kInnerR, kA0, kA1, kInnerW, vis(alpha(track, followTrack(kInnerAlpha)), PowerColour.EMPTY), false);
            part(PowerMeter.PART_EMPTY);
            if (look.marks) {
                for (int i = 0; i <= Theme.POWER_M_TICKS; i++) {
                    tick(cx, cy, r + kTickR0Gap, r + (i % 2 == 0 ? kMajorLen : kMinorLen), ang(kA0, kA1, i / (double) Theme.POWER_M_TICKS), kTickW, vis(alpha(muted, kTickAlpha), PowerColour.MARK));
                }
            }
            double d0 = ang(kA0, kA1, zt);
            double d1 = ang(kA0, kA1, t);
            if (mag > Theme.POWER_M_MARKER_MIN / Theme.PERCENT) {
                int k = (int) Math.max(kKMin, Math.min(kKMax, Math.ceil(Math.abs(d1 - d0) / kStepDeg)));
                double kq = kSpreadNumerator / k;
                for (int j = 0; j < k; j++) {
                    double u = j / (double) k;
                    int c = colAt(sideA, mag * (u + 1) / 2);
                    double from = d0 + (d1 - d0) * u;
                    arc(cx, cy, r, from, d1, kW1, alpha(c, kA120 * kq), false);
                    part(PowerMeter.PART_SOFT);
                    arc(cx, cy, r, from, d1, kW2, alpha(c, kA2 * kq), false);
                    part(PowerMeter.PART_SOFT);
                    arc(cx, cy, r, from, d1, kW3, alpha(c, kA3 * kq), false);
                    part(PowerMeter.PART_SOFT);
                }
                halo(px(cx, r, d1), py(cy, r, d1), kFlareR, tip(), 1);
            }
            tick(cx, cy, kZeroRIn, kZeroROut, ang(kA0, kA1, zt), kZeroW, vis(alpha(ink, kZeroAlpha), PowerColour.MARK));
            text(figure(), cx, kFigureY, kFigureSize, PowerMeter.CENTRE, figureInk());
            if (look.labels) {
                text(word(), cx, kWordY, kWordSize, PowerMeter.CENTRE, mag < Theme.POWER_ZERO_SHARE ? muted : tip());
            }
            sides(kSideXL, kSideXR, kSideY, kSideSize);
            glow(px(cx, r, d1), py(cy, r, d1), kFlareR);
        }

        /* ------------------------------------------------------------ 23 Light blade */

        /** g: x0, w, y0, h, slab pad, slab radius, slab alpha, line alpha, hairline w, blade alpha, shine dy, shine h, shine alpha, spot r, core r, dot r, centre overhang, mark gap, major len, minor len, label dy, label size, side y, side size, label inset. */
        void blade() {
            Slots g = new Slots(Theme.POWER_M_BLADE);
            double kX0 = g.next();
            double kW = g.next();
            double kY0 = g.next();
            double kH = g.next();
            double kSlabPad = g.next();
            double kSlabRadius = g.next();
            double kSlabAlpha = g.next();
            double kLineAlpha = g.next();
            double kHairlineW = g.next();
            double kBladeAlpha = g.next();
            double kShineDy = g.next();
            double kShineH = g.next();
            double kShineAlpha = g.next();
            double kSpotR = g.next();
            double kCoreR = g.next();
            double kDotR = g.next();
            double kCentreOverhang = g.next();
            double kMarkGap = g.next();
            double kMajorLen = g.next();
            double kMinorLen = g.next();
            double kLabelDy = g.next();
            double kLabelSize = g.next();
            double kSideY = g.next();
            double kSideSize = g.next();
            double kLabelInset = g.next();
            double x0 = kX0;
            double bw = kW;
            double y0 = kY0;
            double bh = kH;
            double mid = y0 + bh / 2;
            rect(x0 - kSlabPad, y0 - kSlabPad, bw + 2 * kSlabPad, bh + 2 * kSlabPad, kSlabRadius, vis(alpha(ink, kSlabAlpha), PowerColour.PANEL));
            part(PowerMeter.PART_GLASS);
            frame(x0 - kSlabPad, y0 - kSlabPad, bw + 2 * kSlabPad, bh + 2 * kSlabPad, kSlabRadius, 1, vis(alpha(muted, kLineAlpha), PowerColour.MARK));
            part(PowerMeter.PART_GLASS);
            rect(x0, mid - kHairlineW / 2, bw, kHairlineW, kHairlineW / 2, track);
            part(PowerMeter.PART_EMPTY);
            double bx = x0 + bw * t;
            if (mag > Theme.POWER_M_MARKER_MIN / Theme.PERCENT) {
                double from = x0 + bw * zt;
                barAlpha = kBladeAlpha;
                bar(true, from, bx, y0, bh, bh / 2, 0, mag, sideA);
                barAlpha = 1;
                rect(Math.min(from, bx), y0 + kShineDy, Math.abs(bx - from), kShineH, kShineH / 2, alpha(Theme.POWER_M_WHITE, kShineAlpha));
                part(PowerMeter.PART_SOFT);
            }
            if (mag >= Theme.POWER_ZERO_SHARE) {
                halo(bx, mid, kSpotR, tip(), 1);
                dot(bx, mid, kCoreR, Theme.POWER_M_WHITE);
                part(PowerMeter.PART_SOFT);
            } else {
                dot(bx, mid, kDotR, muted);
            }
            if (both) {
                line(x0 + bw * zt, y0 - kCentreOverhang, x0 + bw * zt, y0 + bh + kCentreOverhang, 1, vis(alpha(ink, kLineAlpha + kLineAlpha), PowerColour.MARK));
            }
            if (look.marks) {
                for (int i = 0; i <= Theme.POWER_M_TICKS; i++) {
                    double x = x0 + bw * i / Theme.POWER_M_TICKS;
                    line(x, y0 + bh + kMarkGap, x, y0 + bh + (i % 2 == 0 ? kMajorLen : kMinorLen), 1, muted);
                    if (look.labels && i % 2 == 0) {
                        text(scale(i / 2), x, y0 + bh + kLabelDy, kLabelSize, PowerMeter.CENTRE, muted);
                    }
                }
            }
            sides(x0 + kLabelInset, x0 + bw - kLabelInset, kSideY, kSideSize);
            glow(bx, mid, kSpotR);
        }

        /* ------------------------------------------------------------ 24 Chevron stack */

        /** g: chevrons, x0, gap, y, half h, half w, halo w, line w, off w, on alpha min, on alpha span, power, off alpha, halo alpha, centre y0, y1, centre w, centre alpha, tick y0, y1, label y, label size, side y, side size, glow r, x l, x r. */
        void chevrons() {
            Slots g = new Slots(Theme.POWER_M_CHEVRON);
            double kChevrons = g.next();
            double kX0 = g.next();
            double kGap = g.next();
            double kY = g.next();
            double kHalfH = g.next();
            double kHalfW = g.next();
            double kHaloW = g.next();
            double kLineW = g.next();
            double kOffW = g.next();
            double kOnAlphaMin = g.next();
            double kOnAlphaSpan = g.next();
            double kPower = g.next();
            // Slot 13 (the off chevrons' alpha) is not used since power-bar D14a R2: they draw in the track colour, so Track opacity and Visibility reach them
            g.next();
            double kHaloAlpha = g.next();
            double kCentreY0 = g.next();
            double kY1 = g.next();
            double kCentreW = g.next();
            double kCentreAlpha = g.next();
            double kTickY0 = g.next();
            double kY119 = g.next();
            double kLabelY = g.next();
            double kLabelSize = g.next();
            double kSideY = g.next();
            double kSideSize = g.next();
            double kGlowR = g.next();
            double kXL = g.next();
            double kXR = g.next();
            int n = (int) kChevrons;
            double lo = Math.min(zt, t);
            double hi = Math.max(zt, t);
            double lead = Double.NaN;
            for (int i = 0; i < n; i++) {
                double tc = (i + Theme.POWER_M_ZERO_AT) / n;
                double x = kX0 + kGap * i + kGap / 2;
                double dir = both && tc < Theme.POWER_M_ZERO_AT ? -1 : 1;
                boolean on = mag > Theme.POWER_ZERO_SHARE && tc >= lo - Theme.POWER_M_EPS && tc <= hi + Theme.POWER_M_EPS;
                double k = Math.abs(tc - zt) / Math.max(Math.abs(t - zt), Theme.POWER_M_EPS);
                int c = on ? at(tc) : track;
                double o = on ? kOnAlphaMin + kOnAlphaSpan * Math.pow(Math.min(1, k), kPower) : 1;
                if (on) {
                    chevron(x, kY, dir, kHalfW, kHalfH, alpha(c, kHaloAlpha * o), kHaloW, PowerMeter.PART_SOFT);
                    if (sideA && tc <= t && t - tc < 1.0 / n) {
                        lead = x;
                    }
                }
                chevron(x, kY, dir, kHalfW, kHalfH, on ? alpha(c, o) : c, on ? kLineW : kOffW, on ? PowerMeter.PART_FILL : PowerMeter.PART_EMPTY);
            }
            if (both) {
                line(kX0 + kGap * n / 2, kCentreY0, kX0 + kGap * n / 2, kY1, kCentreW, vis(alpha(ink, kCentreAlpha), PowerColour.MARK));
            }
            if (look.marks) {
                for (int k = 0; k <= Theme.POWER_M_TICKS / 2; k++) {
                    double x = kX0 + kGap * n * k / (Theme.POWER_M_TICKS / 2);
                    line(x, kTickY0, x, kY119, 1, muted);
                    if (look.labels) {
                        text(scale(k), x, kLabelY, kLabelSize, PowerMeter.CENTRE, muted);
                    }
                }
            }
            sides(kXL, kXR, kSideY, kSideSize);
            if (!Double.isNaN(lead)) {
                glow(lead, kY, kGlowR);
            }
        }

        private void chevron(double x, double y, double dir, double halfW, double halfH, int colour, double width, int part) {
            line(x - halfW * dir, y - halfH, x + halfW * dir, y, width, colour);
            part(part);
            line(x + halfW * dir, y, x - halfW * dir, y + halfH, width, colour);
            part(part);
        }

        /* ------------------------------------------------------------ 25 Orbit comet */

        /** g: cx, cy, r, a0, a1, dash w, dash deg, gap deg, inner r, inner w, inner alpha, orbit w, tick gap, major len, minor len, tick w, tick alpha, trail w, trail alpha, spacing deg, rad0, rad span, rad power, halo mult, halo alpha 0, 1, core alpha 0, 1, head halo r, head r, rest r, zero r in, out, zero w, zero alpha, figure size, figure y, word y, word size, side y, side size, x l, x r. */
        void orbit() {
            Slots g = new Slots(Theme.POWER_M_ORBIT);
            double kCx = g.next();
            double kCy = g.next();
            double kR = g.next();
            double kA0 = g.next();
            double kA1 = g.next();
            double kDashW = g.next();
            double kDashDeg = g.next();
            double kGapDeg = g.next();
            double kInnerR = g.next();
            double kInnerW = g.next();
            double kInnerAlpha = g.next();
            double kOrbitW = g.next();
            double kTickGap = g.next();
            double kMajorLen = g.next();
            double kMinorLen = g.next();
            double kTickW = g.next();
            double kTickAlpha = g.next();
            double kTrailW = g.next();
            double kTrailAlpha = g.next();
            double kSpacingDeg = g.next();
            double kRad0 = g.next();
            double kRadSpan = g.next();
            double kRadPower = g.next();
            double kHaloMult = g.next();
            double kHaloAlpha0 = g.next();
            double k1 = g.next();
            double kCoreAlpha0 = g.next();
            double k127 = g.next();
            double kHeadHaloR = g.next();
            double kHeadR = g.next();
            double kRestR = g.next();
            double kZeroRIn = g.next();
            double kOut = g.next();
            double kZeroW = g.next();
            double kZeroAlpha = g.next();
            double kFigureSize = g.next();
            double kFigureY = g.next();
            double kWordY = g.next();
            double kWordSize = g.next();
            double kSideY = g.next();
            double kSideSize = g.next();
            double kXL = g.next();
            double kXR = g.next();
            double cx = kCx;
            double cy = kCy;
            double r = kR;
            for (double d = 0; d < Theme.POWER_M_FULL_TURN; d += kDashDeg + kGapDeg) {
                arc(cx, cy, r, d, d + kDashDeg, kDashW, track, false);
                part(PowerMeter.PART_EMPTY);
            }
            ring(cx, cy, kInnerR, kInnerW, vis(alpha(track, followTrack(kInnerAlpha)), PowerColour.EMPTY));
            part(PowerMeter.PART_EMPTY);
            arc(cx, cy, r, kA0, kA1, kOrbitW, track, true);
            part(PowerMeter.PART_EMPTY);
            if (look.marks) {
                for (int i = 0; i <= Theme.POWER_M_TICKS; i++) {
                    tick(cx, cy, r + kTickGap, r + (i % 2 == 0 ? kMinorLen : kMajorLen), ang(kA0, kA1, i / (double) Theme.POWER_M_TICKS), kTickW, vis(alpha(muted, kTickAlpha), PowerColour.MARK));
                }
            }
            double d0 = ang(kA0, kA1, zt);
            double d1 = ang(kA0, kA1, t);
            double len = Math.abs(d1 - d0);
            double sign = d1 >= d0 ? 1 : -1;
            if (len > Theme.POWER_M_MIN_DEG && mag > Theme.POWER_M_MARKER_MIN / Theme.PERCENT) {
                arc(cx, cy, r, d0, d1, kTrailW, alpha(tip(), kTrailAlpha), false);
                part(PowerMeter.PART_SOFT);
                int n = (int) Math.floor(len / kSpacingDeg);
                for (int j = 0; j <= n; j++) {
                    double u = j / (double) Math.max(1, n);
                    double deg = d0 + sign * len * u;
                    double rad = kRad0 + kRadSpan * Math.pow(u, kRadPower);
                    int c = colAt(sideA, mag * u);
                    dot(px(cx, r, deg), py(cy, r, deg), rad * kHaloMult, alpha(c, kHaloAlpha0 + (k1 - kHaloAlpha0) * u));
                    part(PowerMeter.PART_SOFT);
                    dot(px(cx, r, deg), py(cy, r, deg), rad, alpha(c, kCoreAlpha0 + (k127 - kCoreAlpha0) * u));
                    part(PowerMeter.PART_SOFT);
                }
                halo(px(cx, r, d1), py(cy, r, d1), kHeadHaloR, tip(), 1);
                dot(px(cx, r, d1), py(cy, r, d1), kHeadR, Theme.POWER_M_WHITE);
                part(PowerMeter.PART_SOFT);
            } else {
                dot(px(cx, r, d0), py(cy, r, d0), kRestR, muted);
            }
            tick(cx, cy, kZeroRIn, kOut, d0, kZeroW, vis(alpha(ink, kZeroAlpha), PowerColour.MARK));
            text(figure(), cx, kFigureY, kFigureSize, PowerMeter.CENTRE, figureInk());
            if (look.labels) {
                text(word(), cx, kWordY, kWordSize, PowerMeter.CENTRE, mag < Theme.POWER_ZERO_SHARE ? muted : tip());
            }
            sides(kXL, kXR, kSideY, kSideSize);
            glow(px(cx, r, d1), py(cy, r, d1), kHeadHaloR);
        }
    }
}
