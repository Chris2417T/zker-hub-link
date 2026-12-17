package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The sprint's sweep meter on the HUD, with the timer in its middle (SP29, SP30, SP31, designer-04 section 1, builder-34): what it shows in each state, how big it is, where it goes in each HUD
 * mode, and its draw plan. Pure Java over the stored settings and {@link SprintContent}, like {@link PowerHud}: the HUD window and view only keep and draw what this gives. The meter is the
 * overlay's Motorsport sweep ({@link SprintSweep}), by the night tokens only, with no unit, range ends or speed on it.
 *
 * <p>A place is the box's left and top in HUD pixels, per mode. With none stored the box is found by a search: at least {@link Theme#SPRINT_HUD_CLEAR_PX} clear of the sign's box in both states of the
 * car's route, and as clear as it can be of the car's boxes of every state the mode shows. A stored place is the user's: it is cut to the area and moved the least distance that clears the sign;
 * with no clear place the meter is not shown.</p>
 */
final class SprintHud {
    /** The slots of {@link Picture#tone}: which palette colour the centre figure takes. */
    static final int TONE_INK = SprintSweep.INK;
    static final int TONE_MUTED = SprintSweep.MUTED;
    static final int TONE_OK = SprintSweep.OK;
    static final int TONE_ZONE = SprintSweep.ZONE;

    /** The one search kept: a mode's default place is worked out again only when what it reads changed. */
    private static String searchKey = "";
    private static int[] searchBox;

    private SprintHud() {
    }

    /** What the meter draws at one moment: the board's scene, the centre text and its colour slot, and the string of all of it. */
    static final class Picture {
        final int state;
        final SprintSweep.Scene scene;
        final String centre;
        /** The text the centre figure is sized for (the clock), which is not always the text shown (a stop shows a dash). */
        final String sizing;
        final int tone;

        Picture(int state, SprintSweep.Scene scene, String centre, String sizing, int tone) {
            this.state = state;
            this.scene = scene;
            this.centre = centre;
            this.sizing = sizing;
            this.tone = tone;
        }

        /** Everything the picture draws as one string: equal strings draw the same meter. */
        String key() {
            StringBuilder b = new StringBuilder();
            b.append(state).append(Theme.SPRINT_KEY_SEP).append(centre).append(Theme.SPRINT_KEY_SEP).append(tone).append(Theme.SPRINT_KEY_SEP).append(scene.level).append(Theme.SPRINT_KEY_SEP).append(scene.done)
                    .append(scene.needle).append(scene.frozen).append(scene.lamps).append(scene.crossed).append(Theme.SPRINT_KEY_SEP).append(scene.ghost);
            for (double d : scene.splits) {
                b.append(Theme.SPRINT_KEY_SEP).append(d);
            }
            for (double d : scene.ticks) {
                b.append(Theme.SPRINT_KEY_SEP).append(d);
            }
            return b.toString();
        }
    }

    // ---- switch, width, size

    /** The "Show on the HUD" switch (on by default). */
    static boolean on(Map<String, ?> m) {
        return SettingsCodec.bool(m, SettingsCodec.SPRINT_HUD_ON, Theme.SPRINT_HUD_DEFAULT_ON);
    }

    /** A width in range and on the step, and not under {@link #leastWidth}. */
    static int clampWidth(int v) {
        int c = Math.max(Theme.SPRINT_HUD_W_MIN, Math.min(Theme.SPRINT_HUD_W_MAX, v));
        return Math.max(leastWidth(), c - (c - Theme.SPRINT_HUD_W_MIN) % Theme.SPRINT_HUD_W_STEP);
    }

    /** The stored width in HUD pixels, else the default. */
    static int width(Map<String, ?> m) {
        return clampWidth(SettingsCodec.integer(m, SettingsCodec.SPRINT_HUD_W, Theme.SPRINT_HUD_W_DEFAULT));
    }

    /** The two edges of the face in use, worked out once per face: {the width from which the whole board is drawn, the least width}. */
    private static final int[][] EDGES = new int[2][];

    private static int[] edges() {
        int face = SprintWidth.b3() ? 1 : 0;
        if (EDGES[face] == null) {
            int full = Theme.SPRINT_HUD_FULL_MIN;
            while (full < Theme.SPRINT_HUD_W_MAX && !digitsHold(false, full)) {
                full += Theme.SPRINT_HUD_W_STEP;
            }
            int least = Theme.SPRINT_HUD_W_MIN;
            while (least < Theme.SPRINT_HUD_W_MAX && !digitsHold(least < full, least)) {
                least += Theme.SPRINT_HUD_W_STEP;
            }
            EDGES[face] = new int[] {full, least};
        }
        return EDGES[face];
    }

    /** Whether the digits of every template are at least the least height on a board (Compact or whole) at a width, in the face in use. */
    private static boolean digitsHold(boolean compact, int w) {
        int h = size(compact, w)[1];
        for (String clock : Theme.SPRINT_HUD_CLOCKS) {
            if (digitHeight(figureSize(compact, clock, w, h)) < Theme.SPRINT_HUD_DIGIT_MIN_PX) {
                return false;
            }
        }
        return true;
    }

    /**
     * The width from which the whole board is drawn: {@link Theme#SPRINT_HUD_FULL_MIN}, or the first width above it at which the whole board still keeps the digits of every template at the least
     * height in the face in use. With the bundled face the whole board's scale at 180 puts the digits of "888.88" at 22.2 px, so there the edge is 196 (H4 and H5 meet here; the chips 160, 200 and 260 are
     * the same either way).
     */
    static int fullMin() {
        return edges()[0];
    }

    /**
     * The least width, on the step, at which the digits of every template stay at least {@link Theme#SPRINT_HUD_DIGIT_MIN_PX} high in the face in use (refuter-29 6 and 7: the edges are worked out
     * per face from the floor). It is the range's own least where that holds; with the bundled face the longest template, "888.88", is 23.97 px at 144, so it is 148.
     */
    static int leastWidth() {
        return edges()[1];
    }

    /** Whether a width draws the cropped board (Compact) and not the whole one. */
    static boolean compact(int w) {
        return w < fullMin();
    }

    /** The box's width and height for a width: the whole board is 70 % as high as wide, the cropped one is in the crop's own shape. */
    static int[] size(int w) {
        return size(compact(w), w);
    }

    private static int[] size(boolean compact, int w) {
        int[] c = Theme.SPRINT_SWEEP_COMPACT;
        return new int[] {w, compact ? Math.round(w * c[3] / (float) c[2]) : Math.round(w * Theme.SPRINT_HUD_FULL_H_PCT / (float) Theme.PERCENT)};
    }

    /** The sprint states that show the meter: from Armed until the panel closes. */
    static boolean shows(int state) {
        return state == SprintRun.ARMED || state == SprintRun.LIGHTS || state == SprintRun.RUNNING || state == SprintRun.DONE || state == SprintRun.STOPPED;
    }

    /** Whether the HUD window is wanted for the meter: the switch is on, a sprint is in a state that shows it, and nothing is hidden. */
    static boolean wanted(boolean switchOn, int state, boolean hidden) {
        return switchOn && !hidden && shows(state);
    }

    // ---- what it shows

    /** The picture of a state (designer-04 1.2), or null where the meter is not shown (Waiting, Resting, Closed). */
    static Picture picture(SprintContent c) {
        if (!shows(c.state)) {
            return null;
        }
        SprintSweep.Scene sc = SprintSweep.of(c);
        sc.bare = true;
        sc.speed = "";
        sc.unit = "";
        String centre = c.clock;
        int tone = TONE_INK;
        if (c.state == SprintRun.ARMED || c.state == SprintRun.LIGHTS) {
            tone = TONE_MUTED;
        } else if (c.state == SprintRun.DONE) {
            sc.level = 1;
            tone = TONE_OK;
        } else if (c.state == SprintRun.STOPPED) {
            sc.needle = false;
            sc.frozen = true;
            centre = Theme.SPRINT_HUD_STOPPED_TEXT;
            tone = TONE_ZONE;
        }
        return new Picture(c.state, sc, centre, c.clock, tone);
    }

    /** The frozen sample the Layout page shows: a Running clock at a share of the range. */
    static Picture sample() {
        SprintSweep.Scene sc = new SprintSweep.Scene();
        sc.bare = true;
        sc.level = Theme.SPRINT_HUD_SAMPLE_LEVEL_PCT / (double) Theme.PERCENT;
        sc.needle = true;
        sc.ticks = SprintSweep.ticks(0, Theme.SPRINT_DEFAULT_END_KMH);
        return new Picture(SprintRun.RUNNING, sc, Theme.SPRINT_HUD_SAMPLE_CLOCK, Theme.SPRINT_HUD_SAMPLE_CLOCK, TONE_INK);
    }

    // ---- the draw plan

    /** The night palette by slot (the HUD draws no day colours). */
    static int[] palette() {
        int[] pal = new int[SprintSweep.COLOURS];
        pal[SprintSweep.INK] = Theme.sprintHudInk;
        pal[SprintSweep.MUTED] = Theme.sprintHudMuted;
        pal[SprintSweep.TRACK] = Theme.sprintHudTrack;
        pal[SprintSweep.FILL] = Theme.sprintHudFill;
        pal[SprintSweep.ZONE] = Theme.sprintHudZone;
        pal[SprintSweep.OK] = Theme.sprintHudOk;
        pal[SprintSweep.PANEL] = Theme.sprintHudPanel;
        pal[SprintSweep.TINT] = Theme.sprintHudTint;
        return pal;
    }

    /** The board's ops in a box {@code w} by {@code h} pixels (the box's own space). */
    static List<PowerMeter.Op> ops(Picture p, int w, int h) {
        return SprintSweep.plan(compact(w), w, h, 1f, palette(), p.scene);
    }

    /** The board's one scale in a box. */
    static float scale(int w, int h) {
        return scale(compact(w), w, h);
    }

    private static float scale(boolean compact, int w, int h) {
        int[] board = SprintLayout.sweepBoard(compact);
        return Math.min(w / (float) board[0], h / (float) board[1]);
    }

    /** The centre figure's middle in the box: across, and the vertical centre of its digits (board y {@link Theme#SPRINT_HUD_FIGURE_Y}). */
    static float[] centre(int w, int h) {
        boolean compact = compact(w);
        int[] board = SprintLayout.sweepBoard(compact);
        float s = scale(w, h);
        float left = compact ? Theme.SPRINT_SWEEP_COMPACT[0] : 0;
        float top = compact ? Theme.SPRINT_SWEEP_COMPACT[1] : 0;
        float ox = (w - board[0] * s) / 2 - left * s;
        float oy = (h - board[1] * s) / 2 - top * s;
        return new float[] {ox + Theme.POWER_METER_CX * s, oy + Theme.SPRINT_HUD_FIGURE_Y * s};
    }

    /** The figure's size in pixels: what the board's figure takes, or what the inner chord holds the clock's template in, in the face in use. */
    static double figureSize(String sizing, int w, int h) {
        return figureSize(compact(w), sizing, w, h);
    }

    private static double figureSize(boolean compact, String sizing, int w, int h) {
        return Math.min(Theme.SPRINT_SWEEP_FIGURE, Theme.SPRINT_SWEEP_CHORD / SprintWidth.clockEm(SprintLayout.template(sizing))) * scale(compact, w, h);
    }

    /** The height of the digits in pixels at a figure size, in the face in use. */
    static double digitHeight(double sizePx) {
        return sizePx * (SprintWidth.b3() ? Theme.SPRINT_B3_CAP_PCT : Theme.SPRINT_CAP_PCT) / Theme.PERCENT;
    }

    /** The centre figure's parts (whole at size, point and tenths smaller) centred on the figure's middle with their digits on {@code base}. */
    static List<SprintFigure.Part> parts(Picture p, int w, int h, float base) {
        return SprintFigure.plan(p.centre, centre(w, h)[0], base, figureSize(p.sizing, w, h), 1f);
    }

    /** The baseline that centres the bundled face's digits on the figure's middle. */
    static float digitBase(int w, int h) {
        return SprintFigure.digitBase(centre(w, h)[1], figureSize("0.0", w, h), 1f);
    }

    /** A colour at a per cent of its own strength. */
    static int withAlpha(int colour, int pct) {
        return (colour & Theme.POWER_ALPHA_KEEP) | (Math.round(Theme.ALPHA_MAX * pct / (float) Theme.PERCENT) << Theme.POWER_ALPHA_SHIFT);
    }

    /** The colour of the centre figure. */
    static int toneColour(int tone) {
        return palette()[tone];
    }

    // ---- places

    private static boolean whole(Object v) {
        return v instanceof Integer || v instanceof Long;
    }

    /** The stored left and top of a mode, or null when it has none. */
    static int[] stored(Map<String, ?> m, HudMode mode) {
        String[] k = SettingsCodec.SPRINT_HUD_KEYS[mode.ordinal()];
        if (!whole(m.get(k[0])) || !whole(m.get(k[1]))) {
            return null;
        }
        return new int[] {SettingsCodec.integer(m, k[0], 0), SettingsCodec.integer(m, k[1], 0)};
    }

    /** The writes that place a mode's meter (after a drag), cut to the area with free movement everywhere inside it. */
    static Map<String, Object> drag(Map<String, ?> m, HudMode mode, int left, int top) {
        int[] area = HudPlaces.area(m);
        int[] wh = size(width(m));
        int[] p = PowerHud.clampPlace(left, top, wh[0], wh[1], area);
        Map<String, Object> out = new HashMap<>();
        String[] k = SettingsCodec.SPRINT_HUD_KEYS[mode.ordinal()];
        out.put(k[0], p[0]);
        out.put(k[1], p[1]);
        return out;
    }

    /** The writes of Reset place for a mode: its two keys removed, so it is at its found default again. */
    static Map<String, Object> reset(HudMode mode) {
        Map<String, Object> out = new HashMap<>();
        for (String key : SettingsCodec.SPRINT_HUD_KEYS[mode.ordinal()]) {
            out.put(key, null);
        }
        return out;
    }

    /** Every place key of every mode, for an Undo snapshot. */
    static String[] placeKeys() {
        String[] out = new String[2 * SettingsCodec.SPRINT_HUD_KEYS.length];
        for (int i = 0; i < SettingsCodec.SPRINT_HUD_KEYS.length; i++) {
            out[2 * i] = SettingsCodec.SPRINT_HUD_KEYS[i][0];
            out[2 * i + 1] = SettingsCodec.SPRINT_HUD_KEYS[i][1];
        }
        return out;
    }

    private static int[] grown(int[] b, int by) {
        return new int[] {b[0] - by, b[1] - by, b[2] + 2 * by, b[3] + 2 * by};
    }

    private static boolean overlap(int[] a, int[] b) {
        return a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
    }

    private static long overlapArea(int x, int y, int w, int h, int[] b) {
        long dx = Math.min(x + w, b[0] + b[2]) - Math.max(x, b[0]);
        long dy = Math.min(y + h, b[1] + b[3]) - Math.max(y, b[1]);
        return dx > 0 && dy > 0 ? dx * dy : 0;
    }

    /**
     * The sign's boxes a mode's meter must stay clear of: left, top, width, height. A stored place is one box; a chosen place ("Beside gear" and the like) moves with the car's state, so the
     * box of each state of the route counts (Z7).
     */
    static int[][] keepOut(Map<String, ?> m, HudMode mode) {
        int choice = HudPlaces.choice(m);
        int size = HudPlaces.size(m);
        int[] area = HudPlaces.area(m);
        List<int[]> out = new ArrayList<>();
        if (choice == 0) {
            int[] b = HudPlaces.box(m, mode);
            out.add(new int[] {b[0], b[1], b[2], b[2]});
        } else {
            for (int nav = 0; nav < 2; nav++) {
                int[] p = HudPlaces.choicePlace(choice, mode, nav == 1, size, area);
                int[] b = HudLayout.box(p[0], p[1], size, area);
                int[] box = {b[0], b[1], b[2], b[2]};
                boolean seen = false;
                for (int[] o : out) {
                    seen |= java.util.Arrays.equals(o, box);
                }
                if (!seen) {
                    out.add(box);
                }
            }
        }
        return out.toArray(new int[0][]);
    }

    /** The car's boxes of every state a mode can show, each grown by the clear gap: the soft cost of the search. Only the band of the car view counts (L8), cruise circles are not obstacles. */
    static int[][] obstacles(Map<String, ?> m, HudMode mode) {
        List<int[]> out = new ArrayList<>();
        int[] states = Theme.HUD_CAR_STATE[mode.ordinal()];
        for (int i = 0; i < states.length; i++) {
            int state = states[i];
            if (i > 0 && state == states[0]) {
                continue;
            }
            int[][] rows = Theme.HUD_CAR_ROWS[state];
            for (int r = 0; r < rows.length; r++) {
                if (state != Theme.HUD_CAR_STANDARD && r == Theme.HUD_CAR_VIEW_ROW) {
                    for (int[] band : HudCar.bands(state)) {
                        out.add(grown(band, Theme.SPRINT_HUD_CLEAR_PX));
                    }
                } else {
                    out.add(grown(rows[r], Theme.SPRINT_HUD_CLEAR_PX));
                }
            }
            if (state == Theme.HUD_CAR_STANDARD) {
                for (int[] row : Theme.HUD_CAR_ROUTE_ROWS) {
                    out.add(grown(row, Theme.SPRINT_HUD_CLEAR_PX));
                }
            }
        }
        if (HudArrows.signalsOn(m) && SignalLook.arrowLook(SignalLook.look(m))) {
            for (int[] a : HudArrows.boxes(m, mode)) {
                out.add(grown(a, Theme.SPRINT_HUD_CLEAR_PX));
            }
        }
        return out.toArray(new int[0][]);
    }

    /** Whether a box is at least the clear gap from every sign box: the grown sign box is not entered. */
    static boolean clear(int[] box, int[][] keep) {
        for (int[] k : keep) {
            if (overlap(box, grown(k, Theme.SPRINT_HUD_CLEAR_PX))) {
                return false;
            }
        }
        return true;
    }

    /**
     * The box moved the least distance that clears every sign box, inside the area, or null when there is no such place. A box already clear is as it is. The moves are to the far side of each sign
     * box on each axis, taken together.
     */
    static int[] clearOf(int[] box, int[][] keep, int[] area) {
        if (clear(box, keep)) {
            return box.clone();
        }
        List<Integer> xs = new ArrayList<>();
        List<Integer> ys = new ArrayList<>();
        xs.add(box[0]);
        ys.add(box[1]);
        int gap = Theme.SPRINT_HUD_CLEAR_PX;
        for (int[] k : keep) {
            xs.add(k[0] + k[2] + gap);
            xs.add(k[0] - gap - box[2]);
            ys.add(k[1] + k[3] + gap);
            ys.add(k[1] - gap - box[3]);
        }
        int[] best = null;
        long bestD = 0;
        for (int x : xs) {
            for (int y : ys) {
                if (x < area[0] || y < area[1] || x + box[2] > area[0] + area[2] || y + box[3] > area[1] + area[3]) {
                    continue;
                }
                int[] at = {x, y, box[2], box[3]};
                long d = (long) (x - box[0]) * (x - box[0]) + (long) (y - box[1]) * (y - box[1]);
                if (clear(at, keep) && (best == null || d < bestD)) {
                    bestD = d;
                    best = at;
                }
            }
        }
        return best;
    }

    /** Every left (or top) the grid gives from {@code lo} to {@code hi}, the last one always included. */
    private static int[] steps(int lo, int hi) {
        if (hi < lo) {
            return new int[0];
        }
        int n = (hi - lo) / Theme.SPRINT_HUD_GRID_PX;
        boolean tail = lo + n * Theme.SPRINT_HUD_GRID_PX != hi;
        int[] out = new int[n + 1 + (tail ? 1 : 0)];
        for (int i = 0; i <= n; i++) {
            out[i] = lo + i * Theme.SPRINT_HUD_GRID_PX;
        }
        if (tail) {
            out[n + 1] = hi;
        }
        return out;
    }

    /** What one width's search found: the box and its cost, or null when no place is clear of the sign. */
    private static long[] search(int w, int[] area, int[][] keep, int[][] obs, int[] anchor, int[] out) {
        int[] wh = size(w);
        int[] xs = steps(area[0], area[0] + area[2] - wh[0]);
        int[] ys = steps(area[1], area[1] + area[3] - wh[1]);
        int ay = anchor[1] - wh[1] / 2;
        long bestCost = 0;
        boolean found = false;
        long bestDist = 0;
        int[] cand = {0, 0, wh[0], wh[1]};
        for (int y : ys) {
            for (int x : xs) {
                cand[0] = x;
                cand[1] = y;
                if (!clear(cand, keep)) {
                    continue;
                }
                long cost = 0;
                for (int[] o : obs) {
                    cost += overlapArea(x, y, wh[0], wh[1], o);
                }
                long dist = (long) (x - anchor[0]) * (x - anchor[0]) + (long) (y - ay) * (y - ay);
                if (!found || cost < bestCost || cost == bestCost && dist < bestDist) {
                    found = true;
                    bestCost = cost;
                    bestDist = dist;
                    out[0] = x;
                    out[1] = y;
                    out[2] = wh[0];
                    out[3] = wh[1];
                }
            }
        }
        return !found ? null : new long[] {bestCost};
    }

    /**
     * A mode's default box (designer-04 1.1): on a 2 px grid over the area, at least the clear gap from the sign's boxes, the least overlap with the car's boxes, then nearest to the right of the
     * sign. If no place is free of the car's boxes at the chosen width the width shrinks in steps down to the least; if none is free even then, the chosen width at the least cost. Null when
     * nothing clears the sign.
     */
    static int[] defaultBox(Map<String, ?> m, HudMode mode) {
        int[] area = HudPlaces.area(m);
        int[][] keep = keepOut(m, mode);
        int[][] obs = obstacles(m, mode);
        int[] sign = HudPlaces.box(m, mode);
        int[] anchor = {sign[0] + sign[2] + Theme.SPRINT_HUD_ANCHOR_PX, sign[1] + sign[2] / 2};
        int chosen = width(m);
        // the owner's default place (CP50), moved the least that clears the sign; a chosen sign place keeps the search
        int[] at = Theme.SPRINT_HUD_DEFAULT_AT[mode.ordinal()];
        for (int w : HudPlaces.choice(m) == 0 ? widths(chosen) : new ArrayList<Integer>()) {
            int[] wh = size(w);
            if (wh[0] > area[2] || wh[1] > area[3]) {
                continue;
            }
            int[] p = PowerHud.clampPlace(area[0] + at[0], area[1] + at[1], wh[0], wh[1], area);
            int[] seeded = clearOf(new int[] {p[0], p[1], wh[0], wh[1]}, keep, area);
            if (seeded != null) {
                return seeded;
            }
        }
        StringBuilder k = new StringBuilder();
        k.append(java.util.Arrays.toString(area)).append(chosen).append(java.util.Arrays.deepToString(keep)).append(java.util.Arrays.deepToString(obs)).append(java.util.Arrays.toString(anchor));
        if (k.toString().equals(searchKey)) {
            return searchBox == null ? null : searchBox.clone();
        }
        int[] found = new int[4];
        int[] result = null;
        List<Integer> widths = widths(chosen);
        for (int w : widths) {
            long[] cost = search(w, area, keep, obs, anchor, found);
            if (cost != null && cost[0] == 0) {
                result = found.clone();
                break;
            }
        }
        for (int i = 0; result == null && i < widths.size(); i++) {
            // none is free of the car's boxes: the widest width that has any place clear of the sign, at its least overlap
            result = search(widths.get(i), area, keep, obs, anchor, found) == null ? null : found.clone();
        }
        searchKey = k.toString();
        searchBox = result == null ? null : result.clone();
        return result;
    }

    /**
     * A mode's meter box now: left, top, width, height in HUD pixels, or null when the area is too small to hold it. A stored place is cut to
     * the area with no keep-out blocking free placement; with none stored it is the found default.
     */
    static int[] box(Map<String, ?> m, HudMode mode) {
        int[] at = stored(m, mode);
        if (at == null) {
            return defaultBox(m, mode);
        }
        int[] area = HudPlaces.area(m);
        for (int w : widths(width(m))) {
            int[] wh = size(w);
            if (wh[0] > area[2] || wh[1] > area[3]) {
                continue;
            }
            int[] p = PowerHud.clampPlace(at[0], at[1], wh[0], wh[1], area);
            return new int[] {p[0], p[1], wh[0], wh[1]};
        }
        return null;
    }

    /** The widths a meter may be drawn at, from the chosen one down in shrink steps to the least (SP40: it hides only when none of them clears the sign). */
    private static List<Integer> widths(int chosen) {
        List<Integer> out = new ArrayList<>();
        int floor = leastWidth();
        for (int w = chosen; w >= floor; w -= Theme.SPRINT_HUD_SHRINK_PX) {
            out.add(w);
        }
        if (out.get(out.size() - 1) > floor) {
            out.add(floor);
        }
        return out;
    }

    /**
     * The meter's box on one frame of a glide: clamped to the area with no keep-out shoving it away from the sign.
     */
    static int[] frame(int[] box, int[] signBox, int[] area) {
        if (box == null || box[2] > area[2] || box[3] > area[3]) {
            return null;
        }
        int[] p = PowerHud.clampPlace(box[0], box[1], box[2], box[3], area);
        return new int[] {p[0], p[1], box[2], box[3]};
    }
}
