package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * What the sprint panel says at one moment (designer-02 sections 2, 4 and 5): the words and numbers of its blocks, taken from the run and nothing else. Pure Java, so a test
 * reads exactly what the drawing will draw. {@link #key} is the one string of what is drawn: a view asks to redraw only when it changes (O38, O39).
 */
final class SprintContent {
    /** One split row's pieces: the end of the row, its time or none. */
    static final class Row {
        final int speed;
        final String time;
        final boolean end;

        Row(int speed, String time, boolean end) {
            this.speed = speed;
            this.time = time;
            this.end = end;
        }
    }

    final int state;
    /** The state's word (the head line), "" while the clock or the result speaks. */
    final String word;
    /** The label of what is measured, "0-100 km/h". */
    final String measure;
    /** The main figure of the clock and the one line under it. */
    final String clock;
    final String sub;
    /** The speed in the measure's unit as text, "--" before a read; the unit; and its share of the end speed (0 to 1) for the rim. */
    final String speed;
    final String unit;
    final double fill;
    final List<Row> rows;
    final boolean simulated;
    final boolean standing;
    /** The limit sign's text (the rail's), "" for none. */
    final String limit;
    /** The developer line: the read faults so far and a bundled font that could not be loaded, "" for none or when developer mode is off. */
    final String dev;
    /** The measure's range in its unit, and the speed's share of that range from the start (0) to the end (1) for the sweep. */
    final int from;
    final int to;
    final double level;

    private SprintContent(int state, String word, String measure, String clock, String sub, String speed, String unit, double fill, List<Row> rows, boolean simulated,
            boolean standing, String limit, String dev, int from, int to, double level) {
        this.from = from;
        this.to = to;
        this.level = level;
        this.state = state;
        this.word = word;
        this.measure = measure;
        this.clock = clock;
        this.sub = sub;
        this.speed = speed;
        this.unit = unit;
        this.fill = fill;
        this.rows = rows;
        this.simulated = simulated;
        this.standing = standing;
        this.limit = limit;
        this.dev = dev;
    }

    /** Seconds and tenths of {@code ms} (never below 0), rounded down so a clock never shows a time not yet reached. */
    static String tenths(double ms) {
        long t = Math.max(0, (long) Math.floor(ms / (Theme.MS_PER_S / Theme.SPRINT_DECIMAL_BASE)));
        return t / Theme.SPRINT_DECIMAL_BASE + "." + t % Theme.SPRINT_DECIMAL_BASE;
    }

    /** The content of a session at {@code now}; {@code limit} is the rail's limit text and {@code devMode} whether the developer line shows. */
    static SprintContent of(SprintSession session, long now, String limit, boolean devMode) {
        SprintRun run = session.run();
        if (run == null) {
            return new SprintContent(SprintRun.CLOSED, "", "", "0.0", "", "--", "", 0, new ArrayList<Row>(), false, false, limit, "", 0, Theme.SPRINT_DEFAULT_END_KMH, 0);
        }
        SprintMeasure m = run.measure();
        int state = run.state();
        String unit = m.unit == SprintMeasure.MPH ? "mph" : "km/h";
        double kmh = run.lastKmh();
        boolean read = !Double.isNaN(kmh);
        double shown = read ? kmh / (m.unit == SprintMeasure.MPH ? Theme.KMH_PER_MPH : 1) : 0;
        String speed = read ? String.valueOf((int) Math.round(shown)) : "--";
        double fill = read ? Math.max(0, Math.min(1, kmh / Math.max(1, m.endKmh()))) : 0;
        String clock;
        String sub;
        SprintResult r = run.result();
        if (state == SprintRun.DONE && r != null) {
            String t = r.text();
            clock = t.substring(r.under() ? "under ".length() : 0, t.length() - " s".length());
            sub = r.under() ? "under" : r.plusMinusText();
        } else {
            clock = tenths(run.elapsedMs(now));
            sub = "";
        }
        String word = session.word(now);
        if (sub.isEmpty()) {
            sub = state == SprintRun.RUNNING ? m.label() : "";
        }
        boolean standing = (state == SprintRun.DONE || state == SprintRun.STOPPED) && read && kmh == 0;
        String dev = !devMode ? "" : session.faults().isEmpty() ? font() : font().isEmpty() ? "read faults " + session.faults().size() : "read faults " + session.faults().size() + Theme.SPRINT_DEV_SEP + font();
        double span = Math.max(1, m.end - m.start);
        double level = read ? Math.max(0, Math.min(1, (shown - m.start) / span)) : 0;
        return new SprintContent(state, word, m.label(), clock, sub, speed, unit, fill, rows(run, m), session.simulated(), standing, limit == null ? "" : limit, dev, m.start, m.end, level);
    }

    /** The developer line's word for a digit font that could not be loaded (the system bold draws instead, SP33), "" while it is loaded or not tried yet. */
    private static String font() {
        return SprintFont.failed() ? Theme.SPRINT_DEV_FONT : "";
    }

    /** The split rows: each planned split, then the end, with the time of those reached (the end's at Done). */
    private static List<Row> rows(SprintRun run, SprintMeasure m) {
        List<Row> out = new ArrayList<>();
        int[] speeds = run.splitSpeeds();
        if (speeds.length == 0) {
            return out;
        }
        for (int s : speeds) {
            String t = null;
            for (SprintRun.Split sp : run.splits()) {
                if (sp.speed == s) {
                    t = tenths(run.splitMs(sp));
                }
            }
            out.add(new Row(s, t, false));
        }
        SprintResult r = run.result();
        out.add(new Row(m.end, run.state() == SprintRun.DONE && r != null ? tenths(r.timeMs) : null, true));
        return out;
    }

    /** The number of split rows the layout is asked for: none with no splits, else the splits and the end (0 or 1 means no column). */
    int rowCount() {
        return rows.size();
    }

    /** The first row shown when only {@code shown} fit: the oldest go first (SprintLayout.firstShown). */
    int firstShown(int shown) {
        int done = 0;
        for (Row row : rows) {
            if (row.time != null) {
                done++;
            }
        }
        return SprintLayout.firstShown(rows.size(), done, Math.min(shown, rows.size()));
    }

    /** Everything this content draws, as one string: equal strings draw the same panel. */
    /** False when the car's speed is not read (drawn as "--"). */
    boolean read() {
        return !"--".equals(speed);
    }

    /** Returns a copy with a smoothly interpolated sweep {@code nextLevel} (keeping exact speed text and split times untouched). */
    SprintContent withLevel(double nextLevel) {
        double clamped = Math.max(0, Math.min(1, nextLevel));
        if (clamped == level) {
            return this;
        }
        return new SprintContent(state, word, measure, clock, sub, speed, unit, from == 0 ? clamped : fill, rows, simulated, standing, limit, dev, from, to, clamped);
    }

    String key() {
        StringBuilder b = new StringBuilder();
        b.append(state).append(Theme.SPRINT_KEY_SEP).append(word).append(Theme.SPRINT_KEY_SEP).append(clock).append(Theme.SPRINT_KEY_SEP).append(sub).append(Theme.SPRINT_KEY_SEP).append(speed).append(Theme.SPRINT_KEY_SEP).append(Math.round(level * Theme.SPRINT_SWEEP_KEY_STEPS)).append(Theme.SPRINT_KEY_SEP).append(simulated).append(Theme.SPRINT_KEY_SEP)
                .append(standing).append(Theme.SPRINT_KEY_SEP).append(limit).append(Theme.SPRINT_KEY_SEP).append(dev).append(Theme.SPRINT_KEY_SEP).append(measure).append(Theme.SPRINT_KEY_SEP).append(from).append(to);
        for (Row row : rows) {
            b.append(Theme.SPRINT_KEY_SEP).append(row.speed).append(row.time);
        }
        return b.toString();
    }
}
