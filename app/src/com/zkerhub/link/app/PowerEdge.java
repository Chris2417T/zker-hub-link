package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The HUD's power edge looks (hud-edge-glow B2, D4, D4a, D7, D10). Pure Java: where a band sits on the visible area's edge, which pieces of it the car's boxes
 * leave, and what each look draws for two shares, handed to a {@link Sink} so a test can record it and the view can replay it. Every number is a
 * {@link Theme} value. The band is drawn through one function, {@link #draw}, that takes an inward offset per edge, so the signal band that shares an edge
 * can be stacked outside it when the two builds are merged.
 */
final class PowerEdge {
    /** What the looks draw: a filled rectangle, and a glow that fades from an edge over a depth. */
    interface Sink {
        void rect(float left, float top, float right, float bottom, int colour);

        /** A glow over {@code left} to {@code right} starting at {@code edgeY} and fading to nothing {@code depth} further, down or up; {@code alpha} 0 to 1 of the colour. */
        void glow(float left, float right, float edgeY, float depth, boolean down, int colour, float alpha);
    }

    private PowerEdge() {
    }

    private static float clamp(float v, float low, float high) {
        return Math.max(low, Math.min(high, v));
    }

    /** The span along the edge a band of {@code lenPct} percent centred {@code posPct} percent off the centre covers: left and right, inside the area. */
    static float[] span(int[] area, int lenPct, int posPct) {
        float length = area[2] * clamp(lenPct, 1, Theme.PERCENT) / Theme.PERCENT;
        float centre = area[0] + area[2] / 2f + area[2] * posPct / (float) Theme.PERCENT;
        float from = clamp(centre - length / 2, area[0], area[0] + area[2] - length);
        return new float[] {from, from + length};
    }

    /**
     * The band on the top or bottom edge: left, top, right, bottom. {@code inward} pushes it that far in from the edge (0 when nothing else sits on it);
     * the thickness and the offset are cut so the band stays inside the area and is at least a pixel thick.
     */
    static float[] band(int[] area, boolean top, int thick, int lenPct, int posPct, int inward) {
        float t = clamp(thick, 1, Math.max(1, area[3]));
        float in = clamp(inward, 0, Math.max(0, area[3] - t));
        float[] s = span(area, lenPct, posPct);
        float y = top ? area[1] + in : area[1] + area[3] - in - t;
        return new float[] {s[0], y, s[1], y + t};
    }

    /**
     * The inward offset per edge (top, bottom) that stacks the power band inside a signal band: the band's thickness and the stack gap on an edge where both are,
     * 0 elsewhere (E7a, D10, D18). Shared means the signal band's edge is one the look draws a band on now (its sides and first side, so Show counts) and a signal band is drawn there in the mode, not an arrow
     * fallback; the signals off, an arrow look and a bar or meter look stack nothing. Only the top and the bottom are listed: the side bands never share an edge with this one.
     */
    static int[] inwardOf(Map<String, ?> m, PowerBar.Look look, HudMode mode) {
        int[] out = new int[2];
        if (!look.hudEdge() || !HudArrows.signalsOn(m)) {
            return out;
        }
        SignalSpec s = SignalSpec.of(m, mode);
        if (!SignalLook.hasPlace(s.look)) {
            return out;
        }
        int[][] ar = HudArrows.boxes(m, mode);
        SignalScene sc = SignalScene.build(s, ar[0], ar[1]);
        boolean drawn = !sc.fellBack(0) || !sc.fellBack(1);
        int e = s.sweepBottom ? 1 : 0;
        boolean own = false;
        boolean[] tops = tops(look);
        for (int k = 0; k < sides(look); k++) {
            own |= tops[firstSide(look) + k] == (e == 0);
        }
        int t = s.bandThickness(e);
        if (drawn && own && t > 0) {
            out[e] = t + Theme.POWER_EDGE_STACK_GAP_PX;
        }
        return out;
    }

    /** How far the look's glow reaches past its band at the most, in pixels: 0 for a look with no glow. */
    static int reachPx(PowerBar.Look look) {
        float r = look.edgeReach / (float) Theme.PERCENT;
        switch (look.hudLook) {
            case PowerBar.LOOK_EDGE_BRIGHT:
                return Math.round((Theme.POWER_EDGE_DEPTH_MIN_PX + Theme.POWER_EDGE_DEPTH_SPAN_PX) * r);
            case PowerBar.LOOK_EDGE_SPLIT:
                return Math.round(Theme.POWER_EDGE_SPLIT_GLOW_PX * r);
            case PowerBar.LOOK_EDGE_TWO:
                return Math.round(Theme.POWER_EDGE_TWO_GLOW_PX * r);
            default:
                return 0;
        }
    }

    /** The edge each band of the look sits on, true for the top: the acceleration's first, then the regeneration's. The chosen edge is where the (acceleration) band sits; two edges put the regeneration on the other (D11). */
    static boolean[] tops(PowerBar.Look look) {
        boolean top = look.edgeAt == PowerBar.EDGE_TOP;
        return look.hudLook == PowerBar.LOOK_EDGE_TWO ? new boolean[] {top, !top} : new boolean[] {top, top};
    }

    /** How many edges the look draws now: two edges draw both with both sides, the one of the side shown otherwise; every other look draws one. */
    static int sides(PowerBar.Look look) {
        return look.hudLook == PowerBar.LOOK_EDGE_TWO && look.show == PowerBar.SHOW_BOTH ? 2 : 1;
    }

    /** The index of the first edge drawn: the regeneration's (the second) for two edges showing the regeneration alone. */
    static int firstSide(PowerBar.Look look) {
        return look.hudLook == PowerBar.LOOK_EDGE_TWO && look.show == PowerBar.SHOW_REGEN ? 1 : 0;
    }

    /** The rectangles the look may touch, band and reach, on the top and the bottom: left, top, right, bottom each; only the edges it uses. */
    static List<float[]> zones(PowerBar.Look look, int[] area, int[] inward) {
        List<float[]> out = new ArrayList<>();
        boolean[] tops = tops(look);
        int reach = reachPx(look);
        for (int k = 0; k < sides(look); k++) {
            int i = firstSide(look) + k;
            float[] b = band(area, tops[i], look.edgeThick, look.edgeLen, look.edgePos, inward[tops[i] ? 0 : 1]);
            float[] z = zone(b, reach, tops[i], area);
            out.add(z);
        }
        return out;
    }

    private static float[] zone(float[] band, int reach, boolean top, int[] area) {
        float room = top ? area[1] + area[3] - band[3] : band[1] - area[1];
        float r = clamp(reach, 0, Math.max(0, room));
        return top ? new float[] {band[0], band[1], band[2], band[3] + r} : new float[] {band[0], band[1] - r, band[2], band[3]};
    }

    /**
     * The pieces of a band's span the car's boxes leave, as left and right pairs: a box (x, y, width, height) blocks the span it covers, with the gap on every side,
     * when it meets the band or its reach with that gap; a piece shorter than the least number of band thicknesses is dropped (D4, D4a).
     */
    static List<float[]> pieces(float[] band, int reach, boolean top, int[] area, int[][] boxes) {
        float[] z = zone(band, reach, top, area);
        int gap = Theme.POWER_EDGE_GAP_PX;
        List<float[]> blocked = new ArrayList<>();
        for (int[] o : boxes) {
            if (o[1] < z[3] + gap && o[1] + o[3] > z[1] - gap && o[0] < z[2] + gap && o[0] + o[2] > z[0] - gap) {
                blocked.add(new float[] {o[0] - gap, o[0] + o[2] + gap});
            }
        }
        java.util.Collections.sort(blocked, new java.util.Comparator<float[]>() {
            @Override
            public int compare(float[] a, float[] b) {
                return a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : 0;
            }
        });
        float least = Theme.POWER_EDGE_PIECE_MIN_THICKS * (band[3] - band[1]);
        List<float[]> out = new ArrayList<>();
        float at = band[0];
        for (float[] b : blocked) {
            if (b[0] > at) {
                add(out, at, Math.min(b[0], band[2]), least);
            }
            at = Math.max(at, b[1]);
        }
        if (at < band[2]) {
            add(out, at, band[2], least);
        }
        return out;
    }

    private static void add(List<float[]> out, float from, float to, float least) {
        if (to - from >= least && to > from) {
            out.add(new float[] {from, to});
        }
    }

    /** Every box a band must stay off in a car state: none (L11, L11a: an edge band is cut by nothing the car draws). */
    static int[][] obstacles(int state) {
        return new int[0][];
    }

    /** The bounding box of the zones: left, top, width, height, with the boxes to keep off appended (x, y, width, height each), the one array the HUD view takes. */
    static int[] box(PowerBar.Look look, int[] area, int[] inward, int[][] boxes) {
        float l = area[0] + area[2];
        float t = area[1] + area[3];
        float r = 0;
        float b = 0;
        for (float[] z : zones(look, area, inward)) {
            l = Math.min(l, z[0]);
            t = Math.min(t, z[1]);
            r = Math.max(r, z[2]);
            b = Math.max(b, z[3]);
        }
        int[] out = new int[4 + 4 * boxes.length];
        out[0] = (int) Math.floor(l);
        out[1] = (int) Math.floor(t);
        out[2] = (int) Math.ceil(r) - out[0];
        out[3] = (int) Math.ceil(b) - out[1];
        for (int i = 0; i < boxes.length; i++) {
            for (int k = 0; k < 4; k++) {
                out[4 + 4 * i + k] = boxes[i][k];
            }
        }
        return out;
    }

    /** The boxes appended to an edge box. */
    static int[][] boxesOf(int[] box) {
        int n = (box.length - 4) / 4;
        int[][] out = new int[n][];
        for (int i = 0; i < n; i++) {
            out[i] = new int[] {box[4 + 4 * i], box[5 + 4 * i], box[6 + 4 * i], box[7 + 4 * i]};
        }
        return out;
    }

    private static float unit(double v) {
        return v > 0 ? (float) Math.min(1, v) : 0;
    }

    /** The portion of a fill [from, to] that lies in a piece: null when none. */
    private static float[] within(float from, float to, float[] piece) {
        float a = Math.max(Math.min(from, to), piece[0]);
        float b = Math.min(Math.max(from, to), piece[1]);
        return b > a ? new float[] {a, b} : null;
    }

    /**
     * Draws the look for the two shares into {@code sink}. {@code inward} is how far each edge's band is pushed in, top then bottom. Idle (both shares 0) draws the
     * track only; a share is measured on the band's nominal length and a part past a cut is not drawn; the acceleration is in its colour and the regeneration in its own.
     */
    static void draw(Sink sink, PowerBar.Look look, int[] area, int[][] boxes, int[] inward, double accel, double regen) {
        boolean[] tops = tops(look);
        int reach = reachPx(look);
        float a = unit(accel);
        float r = unit(regen);
        int[] flat = flatColours(look, a, r);
        int accelColour = flat[0];
        int regenColour = flat[1];
        int track = PowerBar.trackColour(look.track, look.vis);
        float strength = look.edgeStr;
        float reachShare = look.edgeReach / (float) Theme.PERCENT;
        boolean one = look.show != PowerBar.SHOW_BOTH;
        float oneShare = look.show == PowerBar.SHOW_ACCEL ? a : r;
        int oneColour = look.show == PowerBar.SHOW_ACCEL ? accelColour : regenColour;
        for (int k = 0; k < sides(look); k++) {
            int side = firstSide(look) + k;
            boolean top = tops[side];
            float[] band = band(area, top, look.edgeThick, look.edgeLen, look.edgePos, inward[top ? 0 : 1]);
            float centre = (band[0] + band[2]) / 2;
            float half = (band[2] - band[0]) / 2;
            List<float[]> pieces = pieces(band, reach, top, area, boxes);
            float edgeY = top ? band[3] : band[1];
            for (float[] p : pieces) {
                if (look.hudLook != PowerBar.LOOK_EDGE_LED && look.track > 0) {
                    sink.rect(p[0], band[1], p[1], band[3], track);
                }
            }
            switch (look.hudLook) {
                case PowerBar.LOOK_EDGE_FILL:
                    for (float[] p : pieces) {
                        if (one) {
                            fill(sink, within(band[0], band[0] + oneShare * (band[2] - band[0]), p), band, oneColour);
                            continue;
                        }
                        fill(sink, within(centre, centre + a * half, p), band, accelColour);
                        fill(sink, within(centre - r * half, centre, p), band, regenColour);
                    }
                    break;
                case PowerBar.LOOK_EDGE_BRIGHT:
                    float m = one ? oneShare : Math.max(a, r);
                    if (m > 0) {
                        int c = one ? oneColour : a >= r ? accelColour : regenColour;
                        float alpha = strengthAlpha(Theme.POWER_EDGE_ALPHA_MIN + Theme.POWER_EDGE_ALPHA_SPAN * m, strength);
                        float depth = Math.round((Theme.POWER_EDGE_DEPTH_MIN_PX + Theme.POWER_EDGE_DEPTH_SPAN_PX * m) * reachShare);
                        for (float[] p : pieces) {
                            sink.rect(p[0], band[1], p[1], band[3], withAlpha(c, alpha));
                            sink.glow(p[0], p[1], edgeY, clamp(depth, 0, zoneRoom(band, top, area)), top, c, alpha);
                        }
                    }
                    break;
                case PowerBar.LOOK_EDGE_SPLIT:
                    float gap = Math.min(Theme.POWER_EDGE_SPLIT_GAP_PX, half);
                    for (float[] p : pieces) {
                        if (one) {
                            glowFill(sink, within(band[0], band[0] + oneShare * (band[2] - band[0]), p), band, edgeY, top, oneColour, strength, reach, area);
                            continue;
                        }
                        glowFill(sink, within(centre + gap, centre + gap + a * (half - gap), p), band, edgeY, top, accelColour, strength, reach, area);
                        glowFill(sink, within(centre - gap - r * (half - gap), centre - gap, p), band, edgeY, top, regenColour, strength, reach, area);
                    }
                    break;
                case PowerBar.LOOK_EDGE_TWO:
                    float share = side == 0 ? a : r;
                    for (float[] p : pieces) {
                        glowFill(sink, within(band[0], band[0] + share * (band[2] - band[0]), p), band, edgeY, top, side == 0 ? accelColour : regenColour, strength, reach, area);
                    }
                    break;
                default:
                    if (one) {
                        oneLeds(sink, look, band, pieces, oneShare, track);
                    } else {
                        leds(sink, look, band, centre, half, pieces, a, r, track);
                    }
                    break;
            }
        }
    }

    /** The colour of the acceleration and of the regeneration for the shares: what every flat fill and glow of the look is drawn in. */
    static int[] flatColours(PowerBar.Look look, double accel, double regen) {
        return new int[] {PowerColour.colourAt(look, true, unit(accel)), PowerColour.colourAt(look, false, unit(regen))};
    }

    /**
     * The alpha a glow of base alpha {@code base} has at a Strength in percent (D11, D11a): the base itself at 100 percent, rising in a straight line up to full
     * alpha at the most and down to nothing at 0, so it rises strictly over the slider and the default is as bright as it was first drawn.
     */
    static float strengthAlpha(float base, float strengthPct) {
        float hundred = Theme.PERCENT;
        float most = Theme.POWER_EDGE_STR_MAX;
        return strengthPct <= hundred ? base * strengthPct / hundred : base + (1 - base) * (strengthPct - hundred) / (most - hundred);
    }

    private static float zoneRoom(float[] band, boolean top, int[] area) {
        return top ? area[1] + area[3] - band[3] : band[1] - area[1];
    }

    private static void fill(Sink sink, float[] f, float[] band, int colour) {
        if (f != null) {
            sink.rect(f[0], band[1], f[1], band[3], colour);
        }
    }

    private static void glowFill(Sink sink, float[] f, float[] band, float edgeY, boolean top, int colour, float strength, int reach, int[] area) {
        if (f == null) {
            return;
        }
        sink.rect(f[0], band[1], f[1], band[3], colour);
        float depth = Math.min(reach, zoneRoom(band, top, area));
        sink.glow(f[0], f[1], edgeY, depth, top, colour, strengthAlpha(Theme.POWER_EDGE_GLOW_ALPHA, strength));
    }

    /**
     * The LED strip: {@code segs} cells per side out from the centre with a gap at the centre; a cell that would meet a cut is dropped whole. The gap between cells
     * is the bar's (12 percent of the thickness, never over a quarter of a cell), so no cell has no width.
     */
    private static void leds(Sink sink, PowerBar.Look look, float[] band, float centre, float half, List<float[]> pieces, float a, float r, int track) {
        int n = look.segs;
        float inner = Math.min(Theme.POWER_EDGE_LED_GAP_PX, half / 2);
        float pitch = (half - inner) / n;
        float gap = PowerBar.gap(band[3] - band[1], pitch);
        for (int i = 0; i < n; i++) {
            for (int dir = 0; dir < 2; dir++) {
                float from = dir == 0 ? centre + inner + i * pitch : centre - inner - (i + 1) * pitch;
                float[] cell = {from + gap / 2, from + pitch - gap / 2};
                if (!whole(cell, pieces)) {
                    continue;
                }
                double share = dir == 0 ? a : r;
                double filled = look.fill == PowerBar.SMOOTH ? PowerBar.cellFill(share, n, i) : PowerBar.lit(share, n) > i ? 1 : 0;
                if (look.track > 0) {
                    sink.rect(cell[0], band[1], cell[1], band[3], track);
                }
                if (filled > 0) {
                    int colour = PowerColour.colourAt(look, dir == 0, share);
                    float w = (float) filled * (cell[1] - cell[0]);
                    // the fill grows from the centre outward inside its cell
                    sink.rect(dir == 0 ? cell[0] : cell[1] - w, band[1], dir == 0 ? cell[0] + w : cell[1], band[3], colour);
                }
            }
        }
    }

    /** The LED strip with one side shown (M9a): all {@code 2 * segs} cells are that side's, lit from the start of the band. */
    private static void oneLeds(Sink sink, PowerBar.Look look, float[] band, List<float[]> pieces, float share, int track) {
        boolean accelSide = look.show == PowerBar.SHOW_ACCEL;
        int total = 2 * look.segs;
        float pitch = (band[2] - band[0]) / total;
        float gap = PowerBar.gap(band[3] - band[1], pitch);
        for (int i = 0; i < total; i++) {
            float from = band[0] + i * pitch;
            float[] cell = {from + gap / 2, from + pitch - gap / 2};
            if (!whole(cell, pieces)) {
                continue;
            }
            double filled = look.fill == PowerBar.SMOOTH ? PowerBar.cellFill(share, total, i) : PowerBar.lit(share, total) > i ? 1 : 0;
            if (look.track > 0) {
                sink.rect(cell[0], band[1], cell[1], band[3], track);
            }
            if (filled > 0) {
                sink.rect(cell[0], band[1], cell[0] + (float) filled * (cell[1] - cell[0]), band[3], PowerColour.colourAt(look, accelSide, share));
            }
        }
    }

    private static boolean whole(float[] cell, List<float[]> pieces) {
        for (float[] p : pieces) {
            if (cell[0] >= p[0] && cell[1] <= p[1]) {
                return true;
            }
        }
        return false;
    }

    private static int withAlpha(int colour, float alpha) {
        return (colour & Theme.POWER_ALPHA_KEEP) | (Math.round(Theme.ALPHA_MAX * clamp(alpha, 0, 1)) << Theme.POWER_ALPHA_SHIFT);
    }
}
