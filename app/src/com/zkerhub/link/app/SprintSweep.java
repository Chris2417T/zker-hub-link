package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * The sprint's Motorsport sweep as a draw plan (SP29 A, designer-03 A, designer-04 section 2.1): the power meter's board (arc, ticks, finish ring, flag) with the speed in its middle, the
 * fill's tip needle, the split lamps, the ghost flag of the best run and the start lamps in the arc's open bottom. Full is the whole board; Compact is cropped to the arc, its ticks are cuts in
 * the track and its finish zone is a tint of the track. Pure Java, ops in drawing order ({@link PowerMeter.Op}), colours from the palette the caller gives (day or night tokens); the view
 * replays it. A TEXT op's {@code y} is the vertical centre of its digits, not a baseline.
 */
final class SprintSweep {
    /** The palette slots a plan colours its ops from. */
    static final int INK = 0;
    static final int MUTED = 1;
    static final int TRACK = 2;
    static final int FILL = 3;
    static final int ZONE = 4;
    static final int OK = 5;
    static final int PANEL = 6;
    static final int TINT = 7;
    static final int COLOURS = 8;
    /** The start lamps: none, the five waiting (Armed), the five lit (Lights), all green (Go). */
    static final int LAMPS_NONE = 0;
    static final int LAMPS_ARMED = 1;
    static final int LAMPS_LIGHTS = 2;
    static final int LAMPS_GO = 3;
    static final int START_LAMPS = 5;
    static final int NO_GHOST = -1;

    private SprintSweep() {
    }

    /** What a plan shows: the fill 0 to 1 over the measure's own range, Done or not, split marks (shares of the range) of which the first {@code crossed} are passed, the ghost share or none, and the texts. */
    static final class Scene {
        double level;
        boolean done;
        boolean needle;
        double[] splits = new double[0];
        int crossed;
        double ghost = NO_GHOST;
        int lamps = LAMPS_NONE;
        double[] ticks = new double[0];
        String speed = "";
        String unit = "";
        String from = "";
        String to = "";
        /** The HUD's meter (S3): the board alone, with no centre text, unit or range ends; its caller draws the centre figure. */
        boolean bare;
        /** The fill stands still after a stop: drawn in the muted ink, not the accent. */
        boolean frozen;
    }

    /** The tick shares of a range {@code from} to {@code to}: steps of the smallest of the split steps that gives at most ten, the end always a tick. */
    static double[] ticks(int from, int to) {
        int span = Math.max(1, to - from);
        int step = Theme.SPRINT_SPLIT_STEPS[Theme.SPRINT_SPLIT_STEPS.length - 1];
        for (int s : Theme.SPRINT_SPLIT_STEPS) {
            if ((span + s - 1) / s <= Theme.SPRINT_SWEEP_MAX_TICKS) {
                step = s;
                break;
            }
        }
        int n = (span + step - 1) / step;
        // a step tick closer to the end than half a step is dropped, so the end tick has no twin beside it
        boolean twin = n > 1 && span - (n - 1) * step < step / 2.0;
        double[] out = new double[twin ? n : n + 1];
        for (int i = 0; i < out.length - 1; i++) {
            out[i] = i * step / (double) span;
        }
        out[out.length - 1] = 1;
        return out;
    }

    /** The scene of what the panel shows now. */
    static Scene of(SprintContent s) {
        Scene sc = new Scene();
        int span = Math.max(1, s.to - s.from);
        sc.level = s.level;
        sc.done = s.state == SprintRun.DONE;
        sc.needle = !sc.done && s.level > 0;
        List<Double> marks = new ArrayList<>();
        int crossed = 0;
        for (SprintContent.Row r : s.rows) {
            if (!r.end) {
                marks.add(Math.max(0, Math.min(1, (r.speed - s.from) / (double) span)));
                crossed += r.time != null ? 1 : 0;
            }
        }
        sc.splits = new double[marks.size()];
        for (int i = 0; i < sc.splits.length; i++) {
            sc.splits[i] = marks.get(i);
        }
        sc.crossed = crossed;
        sc.lamps = s.state == SprintRun.ARMED ? LAMPS_ARMED : s.state == SprintRun.LIGHTS ? ("Go".equals(s.word) ? LAMPS_GO : LAMPS_LIGHTS) : LAMPS_NONE;
        sc.ticks = ticks(s.from, s.to);
        sc.speed = s.speed;
        sc.unit = s.unit;
        sc.from = String.valueOf(s.from);
        sc.to = String.valueOf(s.to);
        return sc;
    }

    private static float bx(double r, double deg) {
        return (float) (Theme.POWER_METER_CX + r * Math.sin(Math.toRadians(deg)));
    }

    private static float by(double r, double deg) {
        return (float) (Theme.POWER_METER_CY - r * Math.cos(Math.toRadians(deg)));
    }

    private static PowerMeter.Op part(PowerMeter.Op o, int part) {
        o.part = part;
        return o;
    }

    /**
     * The plan for a box {@code w} by {@code h} pixels: Full or {@code compact}, scaled by the board's one scale into the middle of the box, so nothing is squashed. {@code pal} holds the colours by slot.
     */
    static List<PowerMeter.Op> plan(boolean compact, float w, float h, float density, int[] pal, Scene sc) {
        List<PowerMeter.Op> out = new ArrayList<>();
        int[] board = SprintLayout.sweepBoard(compact);
        float s = Math.min(w / board[0], h / board[1]);
        float left = compact ? Theme.SPRINT_SWEEP_COMPACT[0] : 0;
        float top = compact ? Theme.SPRINT_SWEEP_COMPACT[1] : 0;
        float ox = (w - board[0] * s) / 2 - left * s;
        float oy = (h - board[1] * s) / 2 - top * s;
        float cx = ox + Theme.POWER_METER_CX * s;
        float cy = oy + Theme.POWER_METER_CY * s;
        float radius = Theme.POWER_METER_R * s;
        float stroke = Theme.POWER_METER_STROKE * s;
        double level = Math.max(0, Math.min(1, sc.level));
        double zone = Theme.POWER_METER_RED_START;
        int lit = sc.done ? pal[OK] : sc.frozen ? pal[MUTED] : pal[FILL];
        out.add(part(new PowerMeter.Op(PowerMeter.ARC, pal[TRACK], cx, cy, radius, PowerMeter.angle(0), Theme.POWER_METER_SWEEP, 0, stroke, false, null, 0), PowerMeter.PART_EMPTY));
        if (compact) {
            out.add(part(new PowerMeter.Op(PowerMeter.ARC, pal[TINT], cx, cy, radius, PowerMeter.angle(zone), Theme.POWER_METER_SWEEP * (float) (1 - zone), 0, stroke, false, null, 0), PowerMeter.PART_EMPTY));
        }
        if (level > 0) {
            out.add(part(new PowerMeter.Op(PowerMeter.ARC, lit, cx, cy, radius, PowerMeter.angle(0), Theme.POWER_METER_SWEEP * (float) level, 0, stroke, false, null, 0), PowerMeter.PART_FILL));
        }
        if (!compact) {
            out.add(new PowerMeter.Op(PowerMeter.ARC, sc.done ? pal[OK] : pal[ZONE], cx, cy, Theme.POWER_METER_RED_R * s, PowerMeter.angle(zone), Theme.POWER_METER_SWEEP * (float) (1 - zone), 0,
                    Theme.POWER_METER_RED_W * s, true, null, 0));
        }
        for (int i = 0; i < sc.ticks.length; i++) {
            float deg = PowerMeter.angle(sc.ticks[i]);
            if (compact) {
                if (i > 0 && i < sc.ticks.length - 1) {
                    out.add(part(new PowerMeter.Op(PowerMeter.LINE, pal[PANEL], ox + bx(Theme.POWER_METER_R - Theme.POWER_METER_STROKE / 2f, deg) * s, oy + by(Theme.POWER_METER_R - Theme.POWER_METER_STROKE / 2f, deg) * s,
                            ox + bx(Theme.POWER_METER_R + Theme.POWER_METER_STROKE / 2f, deg) * s, oy + by(Theme.POWER_METER_R + Theme.POWER_METER_STROKE / 2f, deg) * s, 0, 0, Theme.SPRINT_SWEEP_CUT_W * s, false, null, 0),
                            PowerMeter.PART_CUT));
                }
            } else {
                boolean even = i % 2 == 0;
                float r1 = even ? Theme.POWER_METER_TICK_R_EVEN : Theme.POWER_METER_TICK_R_ODD;
                out.add(new PowerMeter.Op(PowerMeter.LINE, pal[MUTED], ox + bx(Theme.POWER_METER_TICK_R0, deg) * s, oy + by(Theme.POWER_METER_TICK_R0, deg) * s, ox + bx(r1, deg) * s, oy + by(r1, deg) * s, 0, 0,
                        (even ? Theme.POWER_METER_TICK_W_EVEN : Theme.POWER_METER_TICK_W_ODD) * s, false, null, 0));
            }
        }
        if (sc.needle && !sc.done && level > 0) {
            float deg = PowerMeter.angle(level);
            // the needle's round cap stays inside the cropped board: its end is a half stroke short of the track's edge
            float r1 = compact ? Theme.POWER_METER_R + (Theme.POWER_METER_STROKE - Theme.SPRINT_SWEEP_NEEDLE_W) / 2f : Theme.SPRINT_SWEEP_NEEDLE_R1;
            out.add(new PowerMeter.Op(PowerMeter.LINE, pal[INK], ox + bx(Theme.SPRINT_SWEEP_NEEDLE_R0, deg) * s, oy + by(Theme.SPRINT_SWEEP_NEEDLE_R0, deg) * s, ox + bx(r1, deg) * s, oy + by(r1, deg) * s, 0, 0,
                    Theme.SPRINT_SWEEP_NEEDLE_W * s, true, null, 0));
        }
        if (!compact) {
            for (int i = 0; i < sc.splits.length; i++) {
                float deg = PowerMeter.angle(sc.splits[i]);
                boolean passed = i < sc.crossed;
                out.add(part(new PowerMeter.Op(PowerMeter.CIRCLE, passed ? pal[INK] : pal[MUTED], ox + bx(Theme.SPRINT_SWEEP_LAMP_R, deg) * s, oy + by(Theme.SPRINT_SWEEP_LAMP_R, deg) * s,
                        Theme.SPRINT_SWEEP_LAMP_DOT * s, 0, 0, 0, passed ? 0 : Theme.POWER_METER_PEAK_W * s / 2, false, null, 0), PowerMeter.PART_MARK));
            }
            if (sc.ghost >= 0) {
                ghost(out, ox, oy, s, PowerMeter.angle(Math.min(1, sc.ghost)), pal[INK]);
            }
        }
        if (sc.lamps != LAMPS_NONE) {
            // Full: under the figure. Compact has no room there (the crop ends above), so the row is above the figure, inside the arc (SP42)
            float lampY = cy + (compact ? Theme.SPRINT_SWEEP_START_DY_COMPACT : Theme.SPRINT_SWEEP_START_DY) * s;
            for (int i = 0; i < START_LAMPS; i++) {
                int colour = sc.lamps == LAMPS_GO ? pal[OK] : sc.lamps == LAMPS_LIGHTS ? pal[ZONE] : pal[MUTED];
                out.add(part(new PowerMeter.Op(PowerMeter.CIRCLE, colour, cx + (i - START_LAMPS / 2) * Theme.SPRINT_SWEEP_START_DX * s, lampY, Theme.SPRINT_SWEEP_START_DOT * s, 0, 0, 0,
                        sc.lamps == LAMPS_ARMED ? Theme.POWER_METER_PEAK_W * s / 2 : 0, false, null, 0), PowerMeter.PART_MARK));
            }
        }
        if (sc.bare) {
            return out;
        }
        float figure = (float) SprintLayout.sweepFigure() * s;
        out.add(new PowerMeter.Op(PowerMeter.TEXT, pal[INK], cx, cy + Theme.SPRINT_SWEEP_FIGURE_DY * s, figure, 0, 0, 0, 0, false, sc.speed, PowerMeter.CENTRE));
        if (Theme.SPRINT_SWEEP_UNIT * s / density >= Theme.SPRINT_TEXT_MIN_DP && !sc.unit.isEmpty()) {
            out.add(new PowerMeter.Op(PowerMeter.TEXT, pal[MUTED], cx, cy + Theme.SPRINT_SWEEP_UNIT_DY * s, Theme.SPRINT_SWEEP_UNIT * s, 0, 0, 0, 0, false, sc.unit, PowerMeter.CENTRE));
        }
        if (!compact && Theme.SPRINT_SWEEP_END_LABEL * s / density >= Theme.SPRINT_TEXT_MIN_DP) {
            float size = Theme.SPRINT_SWEEP_END_LABEL * s;
            float r = Theme.SPRINT_SWEEP_END_R;
            out.add(new PowerMeter.Op(PowerMeter.TEXT, pal[MUTED], ox + bx(r, PowerMeter.angle(0)) * s, oy + by(r, PowerMeter.angle(0)) * s, size, 0, 0, 0, 0, false, sc.from, PowerMeter.CENTRE));
            out.add(new PowerMeter.Op(PowerMeter.TEXT, pal[MUTED], ox + bx(r, PowerMeter.angle(1)) * s, oy + by(r, PowerMeter.angle(1)) * s, size, 0, 0, 0, 0, false, sc.to, PowerMeter.CENTRE));
        }
        return out;
    }

    /** The ghost of the best run: the power meter's peak mark and flag, at the best run's share. */
    private static void ghost(List<PowerMeter.Op> out, float ox, float oy, float s, float deg, int colour) {
        out.add(new PowerMeter.Op(PowerMeter.LINE, colour, ox + bx(Theme.POWER_METER_PEAK_R0, deg) * s, oy + by(Theme.POWER_METER_PEAK_R0, deg) * s, ox + bx(Theme.POWER_METER_PEAK_R1, deg) * s,
                oy + by(Theme.POWER_METER_PEAK_R1, deg) * s, 0, 0, Theme.POWER_METER_PEAK_W * s, true, null, 0));
        float hx = (float) Math.cos(Math.toRadians(deg));
        float hy = (float) Math.sin(Math.toRadians(deg));
        float x = bx(Theme.POWER_METER_FLAG_R, deg);
        float y = by(Theme.POWER_METER_FLAG_R, deg);
        out.add(new PowerMeter.Op(PowerMeter.FLAG, colour, ox + bx(Theme.POWER_METER_PEAK_R1, deg) * s, oy + by(Theme.POWER_METER_PEAK_R1, deg) * s, ox + (x - Theme.POWER_METER_FLAG_HALF * hx) * s,
                oy + (y - Theme.POWER_METER_FLAG_HALF * hy) * s, ox + (x + Theme.POWER_METER_FLAG_HALF * hx) * s, oy + (y + Theme.POWER_METER_FLAG_HALF * hy) * s, 0, false, null, 0));
    }
}
