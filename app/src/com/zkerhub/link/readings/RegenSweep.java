package com.zkerhub.link.readings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Regen sweep step (power-bar D24, D24a, D24b): a drive step that needs no touch once it has started. A fixed set of ids
 * (pedals, speed, power flow and its siblings) is read every round, plus any name-matched ids the caller passes (none today: D24d
 * dropped them, the screen passes an empty list). A round aims at {@link #ROUND_TARGET_MS}; when the
 * whole set is slower than that, the fixed ids still go every round and the name-matched ids are spread over rounds. Only values
 * that changed since the last round are written, each with its time. Reads only, through {@link Source} (the reader and its
 * reflection gate); nothing here can change the car.
 */
final class RegenSweep {
    static final String STEP_ID = "regenSweep";
    /** A round should take no longer than this (D24). The next one starts this long after the last one started, or at once if it ran over. */
    static final long ROUND_TARGET_MS = 100;
    /** The run's own caps (D24b O1): change records or capture bytes, whichever comes first; the rest are counted. */
    static final int MAX_RECORDS = 60_000;
    static final long MAX_BYTES = 8L * 1024 * 1024;
    /** What one record costs besides its text, in bytes (the JSON around it). */
    static final int RECORD_OVERHEAD = 160;
    /** A gap between two rounds longer than this is counted (D24b O2). */
    static final long GAP_MS = 1_000;
    /** Name tokens that select an id: equal to one of these, or starting with {@link #TOKEN_PREFIX} (D24b O3). */
    static final List<String> TOKENS = Collections.unmodifiableList(Arrays.asList("CURRENT", "TORQUE", "POWER", "ENERGY", "KW"));
    static final String TOKEN_PREFIX = "REGEN";

    static final String HEADER = "probe:regenHeader";
    static final String END = "probe:regenEnd";
    /** Written when a round throws, just before the sweep closes (D24c). */
    static final String ERROR = "probe:regenError";

    /** The fixed ids, read every round: id and what it is called in the header. */
    private static final Object[][] FIXED = {
        {CarSensors.SPEED, "speed"},
        {CarSensors.ACCEL_DEPTH, "accelerator depth"},
        {CarSensors.BRAKE_DEPTH, "brake depth"},
        {CarSensors.POWER_FLOW, "power flow"},
        {0x24010102, "power flow 2"},
        {0x24010103, "power flow 3"},
        {0x2401010E, "power flow 0E"},
        {0x2401010F, "power flow 0F"},
        {0x24010110, "power flow 10"},
        {0xA0008005, "pack voltage (unverified)"},
        {0x24140200, "work current 1"},
        {0x24150200, "work current 2"},
        {0x24215C00, "regen mode bar"},
        {0x20020500, "regen setting 1"},
        {0x22050300, "regen setting 2"}};

    /** What a round may ask of the car: one value, through the reader. */
    interface Source {
        EcarxReader.Reading read(VehicleSignals.Signal s);
    }

    /* ------------------------------------------------------------------ pure parts */

    /** True if a constant name has a token equal to CURRENT, TORQUE, POWER, ENERGY or KW, or starting with REGEN (case-insensitive). */
    static boolean nameMatches(String constantName) {
        for (String token : constantName.toUpperCase(Locale.US).split("_")) {
            if (TOKENS.contains(token) || token.startsWith(TOKEN_PREFIX)) {
                return true;
            }
        }
        return false;
    }

    /** The fixed ids as signals: a known signal of that id if there is one, else a support-check one, else a guess by the id's top byte. */
    static List<VehicleSignals.Signal> fixedSignals(List<VehicleSignals.Signal> readable) {
        List<VehicleSignals.Signal> out = new ArrayList<>();
        for (Object[] f : FIXED) {
            int id = (Integer) f[0];
            VehicleSignals.Signal found = null;
            for (VehicleSignals.Signal s : VehicleSignals.ALL) {
                if (s.id == id && found == null) {
                    found = s;
                }
            }
            for (VehicleSignals.Signal s : readable) {
                if (s.id == id && found == null) {
                    found = s;
                }
            }
            // The pedals and speed are read by value, as the app reads them: a support list that holds them as events gives 255 (D24d)
            if (found != null && id >>> 24 == 0 && found.kind != VehicleSignals.Kind.SENSOR_VALUE) {
                found = new VehicleSignals.Signal(found.key, VehicleSignals.Kind.SENSOR_VALUE, id, 0, found.note);
            }
            out.add(found != null ? found : new VehicleSignals.Signal((String) f[1],
                    id >>> 24 == 0 ? VehicleSignals.Kind.SENSOR_VALUE : VehicleSignals.Kind.FUNCTION, id, 0, (String) f[1]));
        }
        return out;
    }

    /** The supported readings whose name matches, in the support check's order, once each, without the ones already fixed or private-looking. */
    static List<VehicleSignals.Signal> matchedSignals(List<VehicleSignals.Signal> readable, List<VehicleSignals.Signal> fixed) {
        Set<String> seen = new HashSet<>();
        for (VehicleSignals.Signal s : fixed) {
            seen.add(s.endpoint());
        }
        List<VehicleSignals.Signal> out = new ArrayList<>();
        for (VehicleSignals.Signal s : readable) {
            String name = s.key.substring(s.key.indexOf('.') + 1);
            if (nameMatches(name) && !Probes.isPrivateConstant(name) && seen.add(s.endpoint())) {
                out.add(s);
            }
        }
        return out;
    }

    /* ------------------------------------------------------------------ the run */

    private final Capture capture;
    private final GuidedSession.Clock wall;
    private final GuidedSession.Clock mono;
    private final String stepId;
    private final Source src;
    private final List<VehicleSignals.Signal> fixed;
    private final List<VehicleSignals.Signal> matched;
    private final NavSweep.Scheduler scheduler;
    private final NavSweep.Host host;
    private final long limitMs;
    private final int maxRecords;
    private final long maxBytes;
    private long startedAt;

    /** Used on the scheduler's thread only. */
    private final Map<String, String> last = new HashMap<>();
    private int perRound;
    private int cursor;
    private boolean roundRobin;
    private boolean started;
    private long lastRoundStart;

    /** Shared with the screen and the end line; held for a moment, never while reading or while asking the host. */
    private final Object stats = new Object();
    private boolean closed;
    private boolean ended;
    private int rounds;
    private long sumMs;
    private long maxMs;
    private long maxGapMs;
    private int gaps;
    private int records;
    private long bytes;
    private int dropped;
    private long calibrationMs;

    RegenSweep(Capture capture, GuidedSession.Clock wall, GuidedSession.Clock mono, String stepId, Source src,
            List<VehicleSignals.Signal> fixed, List<VehicleSignals.Signal> matched, long limitMs, NavSweep.Scheduler scheduler,
            NavSweep.Host host) {
        this(capture, wall, mono, stepId, src, fixed, matched, limitMs, scheduler, host, MAX_RECORDS, MAX_BYTES);
    }

    /** As above with the run's caps given (tests only: the real ones are {@link #MAX_RECORDS} and {@link #MAX_BYTES}). */
    RegenSweep(Capture capture, GuidedSession.Clock wall, GuidedSession.Clock mono, String stepId, Source src,
            List<VehicleSignals.Signal> fixed, List<VehicleSignals.Signal> matched, long limitMs, NavSweep.Scheduler scheduler,
            NavSweep.Host host, int maxRecords, long maxBytes) {
        this.capture = capture;
        this.wall = wall;
        this.mono = mono;
        this.stepId = stepId;
        this.src = src;
        this.fixed = fixed;
        this.matched = matched;
        this.limitMs = limitMs;
        this.maxRecords = maxRecords;
        this.maxBytes = maxBytes;
        this.scheduler = scheduler;
        this.host = host;
        this.startedAt = wall.now();
    }

    /** The ids chosen at the start: the fixed ones, then the name-matched ones. */
    List<VehicleSignals.Signal> fixed() {
        return fixed;
    }

    List<VehicleSignals.Signal> matched() {
        return matched;
    }

    /** Name-matched ids read per round: all of them, or a slice when the whole set is slower than the target. */
    int perRound() {
        return perRound;
    }

    boolean roundRobin() {
        return roundRobin;
    }

    int rounds() {
        synchronized (stats) {
            return rounds;
        }
    }

    int records() {
        synchronized (stats) {
            return records;
        }
    }

    int dropped() {
        synchronized (stats) {
            return dropped;
        }
    }

    /** The line the screen shows under the readings while it runs. */
    String liveText() {
        synchronized (stats) {
            if (rounds == 0) {
                return "Starting… " + (fixed.size() + matched.size()) + " values chosen.";
            }
            return String.format(Locale.US, "Reading %d values · round %d · %d ms (slowest %d ms) · %d changes written",
                    fixed.size() + matched.size(), rounds, sumMs / rounds, maxMs, records);
        }
    }

    /** The first look at the clock and the first round, now. Called once, after the step has started. */
    void begin() {
        startedAt = wall.now();
        scheduler.run(0, new Runnable() {
            @Override
            public void run() {
                try {
                    calibrate();
                } catch (Throwable t) {
                    fail(t);
                }
            }
        });
    }

    /** The step ended: nothing more is read or written. */
    void close() {
        synchronized (stats) {
            closed = true;
        }
        scheduler.stop();
    }

    /** A round or the calibration threw: one error line (if the step still runs), then the sweep closes. */
    private void fail(Throwable t) {
        final String text = EcarxReader.describe(t);
        try {
            host.whileRunning(new Runnable() {
                @Override
                public void run() {
                    long at = wall.now();
                    capture.read(at, ERROR, stepId, at - startedAt, null, text);
                }
            });
        } catch (Throwable ignored) {
            // the sweep closes whatever the host did
        }
        close();
    }

    private boolean isClosed() {
        synchronized (stats) {
            return closed;
        }
    }

    private String readClean(VehicleSignals.Signal s) {
        EcarxReader.Reading r;
        try {
            r = src.read(s);
        } catch (Throwable t) {
            r = new EcarxReader.Reading(null, EcarxReader.describe(t), 0);
        }
        return NavSweep.clean(false, r.text());
    }

    /** One timed read of every id, nothing kept: it decides whether the name-matched ids must be spread over rounds. Then the header. */
    private void calibrate() {
        if (isClosed() || host.over()) {
            close();
            return;
        }
        long t0 = mono.now();
        for (VehicleSignals.Signal s : fixed) {
            readClean(s);
        }
        long t1 = mono.now();
        for (VehicleSignals.Signal s : matched) {
            readClean(s);
        }
        long t2 = mono.now();
        long fixedMs = t1 - t0;
        long matchedMs = t2 - t1;
        int n = matched.size();
        perRound = n;
        roundRobin = fixedMs + matchedMs > ROUND_TARGET_MS && n > 0;
        if (roundRobin) {
            double each = Math.max(1e-9, (double) matchedMs / n);
            perRound = (int) Math.max(1, Math.min(n, Math.floor((ROUND_TARGET_MS - fixedMs) / each)));
        }
        synchronized (stats) {
            calibrationMs = t2 - t0;
        }
        final String header = headerText(fixedMs, matchedMs);
        if (!host.whileRunning(new Runnable() {
            @Override
            public void run() {
                long at = wall.now();
                capture.read(at, HEADER, stepId, at - startedAt, null, header);
            }
        })) {
            close();
            return;
        }
        schedule(0);
    }

    private String headerText(long fixedMs, long matchedMs) {
        Json.Arr fixedIds = Json.arr();
        for (VehicleSignals.Signal s : fixed) {
            fixedIds.add(VehicleSignals.hex(s.id) + " " + s.key);
        }
        Json.Arr matchedIds = Json.arr();
        for (VehicleSignals.Signal s : matched) {
            matchedIds.add(VehicleSignals.hex(s.id) + " " + s.key);
        }
        Json.Arr tokens = Json.arr();
        for (String t : TOKENS) {
            tokens.add(t);
        }
        tokens.add(TOKEN_PREFIX + "*");
        int n = matched.size();
        return Json.obj().put("fixed", fixedIds).put("matched", matchedIds).put("tokens", tokens).put("limitMs", limitMs)
                .put("targetMs", ROUND_TARGET_MS).put("calibrationMs", fixedMs + matchedMs).put("calibrationFixedMs", fixedMs)
                .put("mode", roundRobin ? "round-robin" : "all")
                .put("fixedEveryRound", true).put("matchedPerRound", perRound)
                .put("roundsPerSweep", roundRobin && perRound > 0 ? (n + perRound - 1) / perRound : 1)
                .put("maxRecords", maxRecords).put("maxBytes", maxBytes).toString();
    }

    private void schedule(long delayMs) {
        scheduler.run(delayMs, new Runnable() {
            @Override
            public void run() {
                try {
                    round();
                } catch (Throwable t) {
                    fail(t);
                }
            }
        });
    }

    /** One round: the fixed ids and this round's name-matched ones, written when they changed. */
    void round() {
        if (isClosed() || host.over()) {
            close();
            return;
        }
        long t0 = mono.now();
        long gap = started ? t0 - lastRoundStart : 0;
        started = true;
        lastRoundStart = t0;
        final List<String[]> changes = new ArrayList<>();
        for (VehicleSignals.Signal s : fixed) {
            note(s, readClean(s), changes);
        }
        int n = matched.size();
        for (int k = 0; k < perRound; k++) {
            VehicleSignals.Signal s = matched.get((cursor + k) % n);
            note(s, readClean(s), changes);
        }
        if (n > 0) {
            cursor = (cursor + perRound) % n;
        }
        if (!host.whileRunning(new Runnable() {
            @Override
            public void run() {
                write(changes);
            }
        })) {
            close();
            return;
        }
        long took = mono.now() - t0;
        synchronized (stats) {
            rounds++;
            sumMs += took;
            maxMs = Math.max(maxMs, took);
            maxGapMs = Math.max(maxGapMs, gap);
            if (gap > GAP_MS) {
                gaps++;
            }
        }
        schedule(Math.max(0, ROUND_TARGET_MS - took));
    }

    /** {endpoint, before, after} when the value differs from the last one seen (or is the first). */
    private void note(VehicleSignals.Signal s, String value, List<String[]> changes) {
        String key = s.endpoint();
        boolean seen = last.containsKey(key);
        String before = last.get(key);
        if (seen && (before == null ? value == null : before.equals(value))) {
            return;
        }
        last.put(key, value);
        changes.add(new String[] {key, before, value});
    }

    /** Runs under the step's lock. Past a cap nothing more is written; what was left out is counted. */
    private void write(List<String[]> changes) {
        long at = wall.now();
        for (String[] c : changes) {
            long size = RECORD_OVERHEAD + c[0].length() + (c[1] == null ? 0 : c[1].length()) + c[2].length();
            synchronized (stats) {
                if (records >= maxRecords || bytes + size > maxBytes) {
                    dropped++;
                    continue;
                }
                records++;
                bytes += size;
            }
            capture.read(at, c[0], stepId, at - startedAt, c[1], c[2]);
        }
    }

    /**
     * The summary line: rounds, round mean and slowest, the longest gap between rounds and how many were over a second (the
     * screen sleeping shows here), records written and dropped. Once; the session calls it just before the end marker.
     */
    void writeEnd() {
        String text;
        synchronized (stats) {
            if (ended) {
                return;
            }
            ended = true;
            text = Json.obj().put("rounds", rounds).put("meanMs", rounds == 0 ? 0 : sumMs / rounds).put("maxMs", maxMs)
                    .put("calibrationMs", calibrationMs).put("maxGapMs", maxGapMs).put("gapsOver1s", gaps).put("records", records)
                    .put("bytes", bytes).put("dropped", dropped).toString();
        }
        long at = wall.now();
        capture.read(at, END, stepId, at - startedAt, null, text);
    }
}
