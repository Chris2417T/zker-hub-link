package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The drawing of the turn-signal looks as plain data (hud-edge-glow D4, D4a, D9): for each side, a group of operations (solid rectangles, linear and radial
 * gradients, polylines, filled or stroked paths) clipped to the pieces of the band that are clear of the car's boxes. Pure Java: it is built once per
 * {@link SignalSpec} and arrow boxes, so the view makes its gradients then and never per frame; a sweep or a march moves by one translate of the whole group.
 * A side whose band would show less than {@link Theme#SIGNAL_MIN_LIT_PX} in the mode falls back to the arrow look there ({@link #fellBack}).
 */
final class SignalScene {
    static final int STILL = 0;
    static final int SWEEP = 1;
    static final int MARCH = 2;
    static final int RECT = 0;
    static final int LINEAR = 1;
    static final int RADIAL = 2;
    static final int PATH = 3;
    static final int LINES = 4;

    /** One drawing operation. {@code g}: RECT l,t,r,b; LINEAR l,t,r,b,x0,y0,x1,y1; RADIAL cx,cy,radius; LINES x,y pairs. {@code at} and {@code alpha}: the gradient's stops. */
    static final class Op {
        int kind;
        float[] g;
        float[] at;
        float[] alpha;
        boolean white;
        float lineW;
        ArrowShapes.Built path;
    }

    /** What one side draws: operations drawn {@code passes} times under each clip (none: unclipped), moved by the motion. */
    static final class Group {
        int motion;
        float dirX;
        float run;
        float tail;
        /** How far past the run the whole shape travels so that no pixel of the tail or the head glow is left lit inside the clip (D12): the longer of the tail and the head radius. */
        float exit;
        int passes = 1;
        int[][] clips;
        Op[] ops = new Op[0];
        int[] bounds;
        /** The march: chevrons across each row, and where the lit part of the row ends once each is lit (a left edge for the left side, a right edge for the right), inner chevron first. */
        int cols;
        float[] reveal;
    }

    final Group[] side = new Group[2];
    private final boolean[] fell = new boolean[2];
    final int look;
    final int rgb;
    final int opacity;

    private SignalScene(SignalSpec s) {
        look = s.look;
        rgb = s.rgb;
        opacity = s.opacity;
    }

    boolean fellBack(int s) {
        return fell[s];
    }

    private static float a(float v, float k) {
        return Math.min(1f, v * k);
    }

    /** The scene of a spec with the two arrow boxes (left, top, width, height), which the arrow looks and every fallback draw in. */
    static SignalScene build(SignalSpec s, int[] leftBox, int[] rightBox) {
        SignalScene sc = new SignalScene(s);
        int[][] boxes = {leftBox, rightBox};
        for (int i = 0; i < 2; i++) {
            Group g = SignalLook.arrowLook(s.look) ? null : edge(s, i);
            if (g == null) {
                sc.fell[i] = !SignalLook.arrowLook(s.look);
                g = arrow(s, boxes[i], i == SignalLook.LEFT);
            }
            sc.side[i] = g;
        }
        return sc;
    }

    private static Group arrow(SignalSpec s, int[] box, boolean left) {
        Group g = new Group();
        List<Op> ops = new ArrayList<>();
        float k = s.strength / (float) Theme.PERCENT;
        if (s.look == SignalLook.HALO) {
            float r = Math.max(box[2], box[3]) / 2f + Theme.SIGNAL_REACH_HALO_PX * s.reach / (float) Theme.PERCENT;
            Op h = new Op();
            h.kind = RADIAL;
            h.g = new float[] {box[0] + box[2] / 2f, box[1] + box[3] / 2f, r};
            h.at = new float[] {0f, 1f};
            h.alpha = new float[] {a(Theme.SIGNAL_HALO_ALPHA, k), 0f};
            ops.add(h);
            g.passes = k > Theme.SIGNAL_PASS_AT_PCT / (float) Theme.PERCENT ? 2 : 1;
            g.bounds = new int[] {(int) (h.g[0] - r), (int) (h.g[1] - r), (int) (h.g[0] + r) + 1, (int) (h.g[1] + r) + 1};
        } else {
            g.bounds = new int[] {box[0] - 1, box[1] - 1, box[0] + box[2] + 1, box[1] + box[3] + 1};
        }
        Op p = new Op();
        p.kind = PATH;
        p.path = ArrowShapes.build(s.shape, box, left);
        p.lineW = p.path.lineW;
        p.alpha = new float[] {1f};
        ops.add(p);
        g.ops = ops.toArray(new Op[0]);
        return g;
    }

    private static Op rect(float l, float t, float r, float b, float alpha) {
        Op o = new Op();
        o.kind = RECT;
        o.g = new float[] {l, t, r, b};
        o.alpha = new float[] {alpha};
        return o;
    }

    private static Op linear(float l, float t, float r, float b, float x0, float y0, float x1, float y1, float[] at, float[] alpha) {
        Op o = new Op();
        o.kind = LINEAR;
        o.g = new float[] {l, t, r, b, x0, y0, x1, y1};
        o.at = at;
        o.alpha = alpha;
        return o;
    }

    private static Op radial(float cx, float cy, float radius, float[] at, float[] alpha, boolean white) {
        Op o = new Op();
        o.kind = RADIAL;
        o.g = new float[] {cx, cy, radius};
        o.at = at;
        o.alpha = alpha;
        o.white = white;
        return o;
    }

    private static int[] clipOf(boolean alongX, int a0, int a1, int c0, int c1) {
        return alongX ? new int[] {a0, c0, a1, c1} : new int[] {c0, a0, c1, a1};
    }

    /** The edge look of one side, or null when it would show less than the least lit length there. */
    private static Group edge(SignalSpec s, int side) {
        int[] ar = s.area;
        int ax = ar[0];
        int ay = ar[1];
        int aw = ar[2];
        int ah = ar[3];
        float k = s.strength / (float) Theme.PERCENT;
        float r = s.reach / (float) Theme.PERCENT;
        int bnd = s.band;
        boolean left = side == SignalLook.LEFT;
        int gap = Theme.SIGNAL_GAP_PX;
        Group g = new Group();
        List<Op> ops = new ArrayList<>();
        if (s.look == SignalLook.SWEEP) {
            float rr = bnd * Theme.SIGNAL_SWEEP_HEAD_BAND + Theme.SIGNAL_REACH_SWEEP_PX * r;
            int foot = (int) Math.ceil(rr + bnd / 2f);
            int c0 = s.sweepBottom ? ay + ah - foot : ay;
            int c1 = s.sweepBottom ? ay + ah : ay + foot;
            int bandTop = s.sweepBottom ? ay + ah - bnd : ay;
            int[] span = EdgeBands.span(ax, aw, s.length, s.pos[side]);
            int centre = (span[0] + span[1]) / 2;
            int lo = left ? span[0] : centre;
            int hi = left ? centre : span[1];
            int[][] pieces = EdgeBands.pieces(lo, hi, c0, c1, true, s.obstacles, gap, 2 * bnd);
            if (pieces.length == 0) {
                return null;
            }
            float start = centre;
            boolean inside = false;
            for (int[] p : pieces) {
                inside |= p[0] <= centre && centre <= p[1];
            }
            if (!inside) {
                start = left ? pieces[0][1] : pieces[0][0];
                for (int[] p : pieces) {
                    start = left ? Math.max(start, p[1]) : Math.min(start, p[0]);
                }
            }
            float end = left ? lo : hi;
            float half = Math.abs(end - start);
            if (half <= 0) {
                return null;
            }
            List<int[]> clips = new ArrayList<>();
            for (int[] p : pieces) {
                int a0 = left ? p[0] : Math.max(p[0], (int) start);
                int a1 = left ? Math.min(p[1], (int) start) : p[1];
                if (a1 > a0) {
                    clips.add(clipOf(true, a0, a1, c0, c1));
                }
            }
            int litLen = 0;
            for (int[] c : clips) {
                litLen += c[2] - c[0];
            }
            if (clips.isEmpty() || litLen < Theme.SIGNAL_MIN_LIT_PX) {
                return null;
            }
            float dir = left ? -1f : 1f;
            float tail = half * Theme.SIGNAL_SWEEP_TAIL_PCT / Theme.PERCENT;
            float kk = Math.min(1f, k);
            float behind = start - dir * tail;
            float glowH = Math.min(foot, bnd * Theme.SIGNAL_TAIL_GLOW_BAND);
            float glowTop = s.sweepBottom ? ay + ah - glowH : ay;
            ops.add(linear(Math.min(start, behind), glowTop, Math.max(start, behind), glowTop + glowH, start, 0, behind, 0, Theme.SIGNAL_TAIL_AT,
                    new float[] {a(Theme.SIGNAL_TAIL_GLOW_ALPHA[0], k), a(Theme.SIGNAL_TAIL_GLOW_ALPHA[1], k), Theme.SIGNAL_TAIL_GLOW_ALPHA[2]}));
            ops.add(linear(Math.min(start, behind), bandTop, Math.max(start, behind), bandTop + bnd, start, 0, behind, 0, Theme.SIGNAL_TAIL_AT,
                    new float[] {kk * Theme.SIGNAL_TAIL_ALPHA[0], kk * Theme.SIGNAL_TAIL_ALPHA[1], kk * Theme.SIGNAL_TAIL_ALPHA[2]}));
            ops.add(radial(start, bandTop + bnd / 2f, rr, Theme.SIGNAL_HEAD_AT,
                    new float[] {a(Theme.SIGNAL_HEAD_ALPHA[0], k), a(Theme.SIGNAL_HEAD_ALPHA[1], k), Theme.SIGNAL_HEAD_ALPHA[2]}, false));
            ops.get(ops.size() - 1).white = true;
            g.motion = SWEEP;
            g.dirX = dir;
            g.run = half;
            g.tail = tail;
            g.exit = Math.max(tail, rr);
            g.passes = k > Theme.SIGNAL_PASS_AT_PCT / (float) Theme.PERCENT ? 2 : 1;
            g.clips = clips.toArray(new int[0][]);
        } else {
            float foot;
            float soft = Theme.SIGNAL_REACH_SOFT_PX * r;
            float neon = Theme.SIGNAL_REACH_NEON_PX * r;
            float corner = Theme.SIGNAL_REACH_CORNER_PX * r;
            switch (s.look) {
                case SignalLook.SOFT:
                    foot = bnd + soft;
                    break;
                case SignalLook.NEON:
                    foot = bnd + neon;
                    break;
                case SignalLook.CORNER:
                    foot = corner;
                    break;
                case SignalLook.MARCH:
                    foot = Theme.SIGNAL_MARCH_INSET_PX + (Theme.SIGNAL_MARCH_COLS - 1) * Theme.SIGNAL_MARCH_COL_PX + Theme.SIGNAL_MARCH_SIZE_PX * Theme.SIGNAL_MARCH_RISE + Theme.SIGNAL_REACH_MARCH_PX * r;
                    break;
                default:
                    foot = bnd;
                    break;
            }
            foot = Math.min(foot, aw);
            int c0 = left ? ax : (int) (ax + aw - foot);
            int c1 = left ? (int) (ax + foot) : ax + aw;
            List<int[]> spans = new ArrayList<>();
            if (s.look == SignalLook.CORNER) {
                int arm = Math.min(ah / 2, Math.round(corner));
                spans.add(new int[] {ay, ay + arm});
                spans.add(new int[] {ay + ah - arm, ay + ah});
            } else {
                spans.add(EdgeBands.span(ay, ah, s.length, s.pos[side]));
            }
            List<int[]> clips = new ArrayList<>();
            int lit = 0;
            for (int[] sp : spans) {
                for (int[] p : EdgeBands.pieces(sp[0], sp[1], c0, c1, false, s.obstacles, gap, 2 * bnd)) {
                    clips.add(clipOf(false, p[0], p[1], c0, c1));
                    lit += p[1] - p[0];
                }
            }
            if (clips.isEmpty() || lit < Theme.SIGNAL_MIN_LIT_PX) {
                return null;
            }
            g.clips = clips.toArray(new int[0][]);
            float x0 = left ? ax : ax + aw;
            float dx = left ? 1f : -1f;
            float bl = left ? ax : ax + aw - bnd;
            int y0 = spans.get(0)[0];
            int y1 = spans.get(spans.size() - 1)[1];
            g.passes = SignalLook.glows(s.look) && k > Theme.SIGNAL_PASS_AT_PCT / (float) Theme.PERCENT ? 2 : 1;
            if (s.look == SignalLook.STRIP) {
                ops.add(rect(bl, y0, bl + bnd, y1, 1f));
            } else if (s.look == SignalLook.SOFT) {
                float t = bnd + soft;
                float f = bnd / t;
                float f1 = f + (1 - f) * Theme.SIGNAL_SOFT_AT[0];
                float f2 = f + (1 - f) * Theme.SIGNAL_SOFT_AT[1];
                float a1 = a(Theme.SIGNAL_SOFT_ALPHA[0], k);
                ops.add(linear(Math.min(x0, x0 + dx * t), y0, Math.max(x0, x0 + dx * t), y1, x0, 0, x0 + dx * t, 0, new float[] {0f, f, f1, f2, 1f},
                        new float[] {a1, a1, a(Theme.SIGNAL_SOFT_ALPHA[1], k), a(Theme.SIGNAL_SOFT_ALPHA[2], k), 0f}));
            } else if (s.look == SignalLook.NEON) {
                float t = bnd + neon;
                ops.add(linear(Math.min(x0, x0 + dx * t), y0, Math.max(x0, x0 + dx * t), y1, x0, 0, x0 + dx * t, 0, new float[] {0f, 1f},
                        new float[] {a(Theme.SIGNAL_NEON_ALPHA, k), 0f}));
                float t2 = bnd + Theme.SIGNAL_NEON_GLOW_PX * r;
                ops.add(linear(Math.min(x0, x0 + dx * t2), y0, Math.max(x0, x0 + dx * t2), y1, x0, 0, x0 + dx * t2, 0, new float[] {0f, 1f},
                        new float[] {a(Theme.SIGNAL_NEON_GLOW_ALPHA, k), 0f}));
                ops.add(rect(bl, y0, bl + bnd, y1, 1f));
            } else if (s.look == SignalLook.CORNER) {
                float rad = corner;
                float len = rad * Theme.SIGNAL_CORNER_ARM;
                float[] at = {0f, Theme.SIGNAL_CORNER_MID_AT, 1f};
                float[] al = {a(Theme.SIGNAL_CORNER_ALPHA, k), a(Theme.SIGNAL_CORNER_MID_ALPHA, k), 0f};
                for (int arm = 0; arm < 2; arm++) {
                    float cy = arm == 0 ? ay : ay + ah;
                    float dy = arm == 0 ? len : -len;
                    ops.add(radial(x0, cy, rad, at, al, false));
                    ops.add(linear(bl, Math.min(cy, cy + dy), bl + bnd, Math.max(cy, cy + dy), 0, cy, 0, cy + dy, new float[] {0f, 1f},
                            new float[] {a(Theme.SIGNAL_CORNER_ALPHA, k), 0f}));
                }
            } else {
                float lw = Math.max(Theme.SIGNAL_MARCH_LINE_MIN_PX, bnd * Theme.SIGNAL_MARCH_LINE_PCT / (float) Theme.PERCENT);
                float sz = Theme.SIGNAL_MARCH_SIZE_PX;
                float hw = sz * Theme.SIGNAL_MARCH_RISE;
                int cols = Theme.SIGNAL_MARCH_COLS;
                g.cols = cols;
                g.reveal = new float[cols];
                // The chevrons point outward and never move: one row of chevrons, the inner one first, lit in turn toward the edge (7 Dec list g)
                for (int j = 0; j < cols; j++) {
                    float xc = left ? ax + Theme.SIGNAL_MARCH_INSET_PX + (cols - 1 - j) * Theme.SIGNAL_MARCH_COL_PX : ax + aw - Theme.SIGNAL_MARCH_INSET_PX - (cols - 1 - j) * Theme.SIGNAL_MARCH_COL_PX;
                    // Halfway to the next chevron; the outer one reaches the area's edge
                    float half = Theme.SIGNAL_MARCH_COL_PX / 2f;
                    g.reveal[j] = j == cols - 1 ? (left ? ax : ax + aw) : left ? xc - half : xc + half;
                }
                float mid = (y0 + y1) / 2f;
                int[] host = clips.get(0);
                int bestH = -1;
                for (int[] c : clips) {
                    if (c[1] <= mid && mid <= c[3]) {
                        host = c;
                        break;
                    }
                    int h = c[3] - c[1];
                    if (h > bestH) {
                        bestH = h;
                        host = c;
                    }
                }
                float y = host[1] <= mid && mid <= host[3] ? mid : (host[1] + host[3]) / 2f;
                for (int j = 0; j < cols; j++) {
                    float xc = left ? ax + Theme.SIGNAL_MARCH_INSET_PX + (cols - 1 - j) * Theme.SIGNAL_MARCH_COL_PX : ax + aw - Theme.SIGNAL_MARCH_INSET_PX - (cols - 1 - j) * Theme.SIGNAL_MARCH_COL_PX;
                    Op o = new Op();
                    o.kind = LINES;
                    o.g = left ? new float[] {xc + hw, y - sz / 2, xc - hw, y, xc + hw, y + sz / 2} : new float[] {xc - hw, y - sz / 2, xc + hw, y, xc - hw, y + sz / 2};
                    o.alpha = new float[] {1f};
                    o.lineW = lw;
                    ops.add(o);
                }
                g.motion = MARCH;
            }
        }
        g.ops = ops.toArray(new Op[0]);
        int[] b = g.clips[0].clone();
        for (int[] c : g.clips) {
            b[0] = Math.min(b[0], c[0]);
            b[1] = Math.min(b[1], c[1]);
            b[2] = Math.max(b[2], c[2]);
            b[3] = Math.max(b[3], c[3]);
        }
        g.bounds = b;
        return g;
    }

    /** The box to redraw for the lit sides, or null when none is lit. */
    int[] bounds(boolean left, boolean right) {
        int[] out = null;
        for (int i = 0; i < 2; i++) {
            if (!(i == 0 ? left : right)) {
                continue;
            }
            int[] b = side[i].bounds;
            out = out == null ? b.clone() : new int[] {Math.min(out[0], b[0]), Math.min(out[1], b[1]), Math.max(out[2], b[2]), Math.max(out[3], b[3])};
        }
        return out;
    }

    /** How many drawing calls one operation makes: a fill with a line (the rounded arrow) is two, every other one. */
    static int drawCount(Op o) {
        return o.kind == PATH && o.path.kind == ArrowShapes.ROUND ? 2 : 1;
    }

    /** How many drawing calls one frame makes with these sides lit: passes times clips (one when unclipped) times each operation's calls. */
    int calls(boolean left, boolean right) {
        int n = 0;
        for (int i = 0; i < 2; i++) {
            if (i == 0 ? left : right) {
                Group g = side[i];
                int ops = 0;
                for (Op o : g.ops) {
                    ops += drawCount(o);
                }
                n += g.passes * Math.max(1, g.clips == null ? 1 : g.clips.length) * ops;
            }
        }
        return n;
    }

    /** What {@link #play} does to a canvas; the painter makes the real calls, a test records them (D12: the count and the motion are checked on a stand-in). */
    interface Sink {
        void save();

        void clip(int left, int top, int right, int bottom);

        void translate(float dx, float dy);

        void op(int side, int index);

        void restore();
    }

    /** Plays the lit sides ({@code elapsed} is the time since each turned on, below 0 for dark): clip to each piece, move by the group's motion, draw each operation. */
    void play(Sink s, long elapsedLeft, long elapsedRight) {
        for (int i = 0; i < 2; i++) {
            long e = i == 0 ? elapsedLeft : elapsedRight;
            if (e < 0) {
                continue;
            }
            Group g = side[i];
            int clips = g.clips == null ? 1 : g.clips.length;
            for (int k = 0; k < clips; k++) {
                s.save();
                if (g.clips != null) {
                    s.clip(g.clips[k][0], g.clips[k][1], g.clips[k][2], g.clips[k][3]);
                }
                float off = offset(g, e);
                if (g.motion == SWEEP) {
                    s.translate(off, 0);
                } else if (g.motion == MARCH) {
                    // The chevrons stay where they are: a clip shows the inner ones first and the rest in turn toward the edge
                    float edge = g.reveal[litColumns(e) - 1];
                    int[] b = g.bounds;
                    if (i == 0) {
                        s.clip(Math.round(edge), b[1], b[2], b[3]);
                    } else {
                        s.clip(b[0], b[1], Math.round(edge), b[3]);
                    }
                }
                for (int pass = 0; pass < g.passes; pass++) {
                    for (int o = 0; o < g.ops.length; o++) {
                        s.op(i, o);
                    }
                }
                s.restore();
            }
        }
    }

    /** Whether any side of the look for this mode fell back to the arrow (the note on the Turn signals and Layout pages, D9, D12). */
    static boolean anyFellBack(Map<String, ?> stored, HudMode mode) {
        int[][] ar = HudArrows.boxes(stored, mode);
        SignalScene sc = build(SignalSpec.of(stored, mode), ar[0], ar[1]);
        return sc.fellBack(0) || sc.fellBack(1);
    }

    /** How many chevrons of a row are lit {@code elapsedMs} into the march: the inner one, then the next, up to the outer, then it starts again (7 Dec list g). */
    static int litColumns(long elapsedMs) {
        return 1 + (int) (elapsedMs % Theme.SIGNAL_MARCH_PERIOD_MS * Theme.SIGNAL_MARCH_COLS / Theme.SIGNAL_MARCH_PERIOD_MS);
    }

    /** The offset along the group's axis at {@code elapsedMs}: the sweep's travel; the march does not move (0). */
    static float offset(Group g, long elapsedMs) {
        if (g.motion == SWEEP) {
            return g.dirX * SweepMotion.travel(elapsedMs, g.run, g.exit);
        }
        return 0f;
    }
}
