package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The sprint timing model (designer-01 section 2, designer-02 O12 and O13, SP12): states, arming, edges, crossings, the accuracy E, the ends without a
 * result and the close rule. No Android types and no clock of its own: every time is the elapsedRealtime stamp (ms) the caller hands in, taken in the
 * middle of the speed read.
 */
final class SprintRun {
    static final int WAITING = 0;
    static final int ARMED = 1;
    static final int LIGHTS = 2;
    static final int RUNNING = 3;
    static final int DONE = 4;
    static final int STOPPED = 5;
    static final int RESTING = 6;
    static final int CLOSED = 7;

    static final int GEAR_UNKNOWN = 0;
    static final int GEAR_D = 1;
    static final int GEAR_OTHER = 2;

    static final int CAUSE_NONE = 0;
    static final int LIFTED = 1;
    static final int NO_SPEED = 2;
    static final int GEAR = 3;
    static final int PAGE_LEFT = 4;
    static final int DRIVE_ENDED = 5;
    static final int TOO_LONG = 6;
    static final int TOO_SLOW = 7;
    static final int NOT_LAUNCH = 8;

    /** One split reached: its speed in the measure's unit, when it was crossed (ms) and the read gap at that read. */
    static final class Split {
        final int speed;
        final double crossMs;
        final double gapMs;

        Split(int speed, double crossMs, double gapMs) {
            this.speed = speed;
            this.crossMs = crossMs;
            this.gapMs = gapMs;
        }
    }

    private final SprintMeasure measure;
    private final int[] splitSpeeds;
    private int state = WAITING;
    private int cause = CAUSE_NONE;

    private int gear = GEAR_UNKNOWN;
    private long gearMs;
    private int notD;

    private long lastGoodMs;
    private boolean haveRead;
    private double lastValue = Double.NaN;
    private int failed;
    private long zeroSinceMs;
    private boolean windowOpen;
    private long armedMs;
    private long goMs;
    private boolean lost;
    /** SP18: the reads failed for half a second while armed, so the run went back to Waiting; the word says so until a good read comes. */
    private boolean noSpeed;
    /** True while the overlay is hidden for one of our screens (SP23a, S14): nothing goes to Armed or Lights, and the standstill window is not kept. */
    private boolean held;

    private final List<double[]> edges = new ArrayList<>();
    private int runFrom;
    private boolean jump;
    private double loMs;
    private double loV;
    private double startRawMs;
    private double startLoMs;
    private double startHiMs;
    private double startSpeed;
    private double startGapMs;
    private double peak;
    private long peakMs;
    private boolean rolling;
    private final List<Double> gaps = new ArrayList<>();
    private final List<Split> splits = new ArrayList<>();
    private SprintResult result;
    private final List<SprintResult> stored = new ArrayList<>();

    SprintRun(SprintMeasure measure, int splitMode) {
        this.measure = measure;
        this.splitSpeeds = measure.splits(splitMode);
    }

    SprintMeasure measure() {
        return measure;
    }

    int state() {
        return state;
    }

    int cause() {
        return cause;
    }

    SprintResult result() {
        return result;
    }

    /** What a finished or stopped run (and its preset splits) leaves to be stored; closing a run never adds to it. */
    List<SprintResult> stored() {
        return stored;
    }

    List<Split> splits() {
        return splits;
    }

    /** The split speeds in the measure's unit, whether crossed or not (the rows of the overlay). */
    int[] splitSpeeds() {
        return splitSpeeds.clone();
    }

    /** The last good speed read in km/h, or NaN before the first. */
    double lastKmh() {
        return lastValue;
    }

    /** The faster sampling (SP1) runs only while armed or running; the normal poll serves every other state. */
    boolean fastSampling() {
        return state == ARMED || state == LIGHTS || state == RUNNING;
    }

    /** Whether the page wants speed reads at all. */
    boolean reading() {
        return state != CLOSED;
    }

    /** The start lights' random hold from a seed (ms), between the Theme limits. */
    static long hold(long seed) {
        long next = seed * Theme.SPRINT_SEED_MUL + Theme.SPRINT_SEED_ADD;
        long span = Theme.SPRINT_HOLD_MAX_MS - Theme.SPRINT_HOLD_MIN_MS + 1;
        return Theme.SPRINT_HOLD_MIN_MS + (next >>> Theme.SPRINT_SEED_SHIFT) % span;
    }

    // ---- inputs

    void gear(long now, int g) {
        if (state == CLOSED || g == GEAR_UNKNOWN) {
            return;
        }
        gear = g;
        gearMs = now;
        notD = g == GEAR_D ? 0 : notD + 1;
        if (state == RUNNING && notD >= Theme.SPRINT_GEAR_READS) {
            abort(GEAR);
        }
    }

    void failedRead(long now) {
        if (state == CLOSED) {
            return;
        }
        failed++;
        windowOpen = false;
        if (state == RUNNING && failed >= Theme.SPRINT_FAIL_READS) {
            abort(NO_SPEED);
        }
        tick(now);
    }

    /** SP18: half a second of failed reads while armed or on the lights: back to Waiting with "Speed lost" (the fast sampler stops with the state). */
    void speedLost(long now) {
        if (state == ARMED || state == LIGHTS) {
            state = WAITING;
            windowOpen = false;
            noSpeed = true;
            lost = false;
        }
    }

    /** One of our screens came to the front (O32, SP23): an armed run, on the lights or resting, is disarmed to Waiting; the sprint itself stays. */
    void disarm() {
        if (state == ARMED || state == LIGHTS || state == RESTING) {
            state = WAITING;
            windowOpen = false;
            lost = false;
        }
    }

    /** The panel is hidden (true) or shown (false): either way the standstill window starts fresh (S13); held, no path leads to Armed or Lights (S14). */
    void hold(boolean on) {
        held = on;
        windowOpen = false;
    }

    /** Starts the lights from Armed; moving before they go out is a jump start. */
    void lights(long now, long holdMs) {
        if (state == ARMED && !held) {
            state = LIGHTS;
            goMs = now + holdMs;
        }
    }

    boolean lightsOut(long now) {
        return state == LIGHTS && now >= goMs;
    }

    /** A tap on a rested run: armed again at once when the car is standing, otherwise it waits for the next stop. */
    void rearm(long now) {
        if (state != RESTING) {
            return;
        }
        windowOpen = false;
        edges.clear();
        if (idleOk(lastValue) && haveRead && (!measure.standing() || gearFresh(now))) {
            arm(now);
        } else {
            state = WAITING;
        }
    }

    /** An end from outside (page left, the drive ended): a run in progress stops and keeps its splits; other states stay as they are. */
    void stop(int why) {
        if (state == RUNNING || state == LIGHTS) {
            abort(why);
        }
    }

    /** An end from outside that keeps nothing (screen off, Hide everything, the drive ending, O29-O31): a run in progress stops with no split stored. */
    void discard(int why) {
        if (state == RUNNING || state == LIGHTS) {
            splits.clear();
            abort(why);
        }
    }

    /** The close button (O12, O13): nothing is stored by it and a run in progress loses its splits; a finished result stays. */
    void close() {
        if (state != DONE) {
            splits.clear();
            result = null;
        }
        state = CLOSED;
    }

    void read(long now, double kmh) {
        if (state == CLOSED) {
            return;
        }
        gapRule(now);
        if (state == CLOSED) {
            return;
        }
        noSpeed = false;
        boolean first = !haveRead;
        long prevMs = lastGoodMs;
        double prevV = lastValue;
        double gap = first ? 0 : now - prevMs;
        boolean edge = !first && kmh != prevV;
        loMs = first ? now : prevMs;
        loV = first ? kmh : prevV;
        double edgeMs = first ? now : (prevMs + now) / 2.0;
        failed = 0;
        haveRead = true;
        lastGoodMs = now;
        lastValue = kmh;
        if (first || edge) {
            edges.add(new double[] {edgeMs, kmh});
            if (state != RUNNING) {
                while (edges.size() > 2) {
                    edges.remove(0);
                }
            }
        }
        switch (state) {
            case WAITING:
            case DONE:
            case STOPPED:
                idle(now, kmh);
                break;
            case RESTING:
                if (!idleOk(kmh)) {
                    state = WAITING;
                    windowOpen = false;
                    lost = false;
                }
                break;
            case ARMED:
            case LIGHTS:
                if (!first && gap >= Theme.SPRINT_FAIL_MS) {
                    // SP15a, SP15b: a crossing never spans a gap; this read decides: moving waits for the stop, otherwise it is the new low point
                    if (launched(kmh)) {
                        state = WAITING;
                        windowOpen = false;
                        lost = true;
                    } else if (!measure.standing()) {
                        lost = true;
                    }
                } else if (launched(kmh)) {
                    begin(now, kmh, gap, edgeMs);
                    running(now, kmh, gap, false);
                }
                break;
            case RUNNING:
                running(now, kmh, gap, true);
                break;
            default:
                break;
        }
        tick(now);
    }

    /** The time rules; reads and the page's own timer both call it. */
    void tick(long now) {
        gapRule(now);
        if (state == ARMED && now - armedMs >= Theme.SPRINT_REST_MS) {
            state = RESTING;
        }
        if (state != RUNNING) {
            return;
        }
        if (!rolling && measure.endKmh() > Theme.SPRINT_LAUNCH_KMH && peak < Theme.SPRINT_LAUNCH_KMH && now - startRawMs >= Theme.SPRINT_LAUNCH_MS) {
            cause = NOT_LAUNCH;
            clearRun();
            state = WAITING;
            windowOpen = false;
        } else if (now - peakMs >= Theme.SPRINT_NO_PEAK_MS) {
            abort(LIFTED);
        } else if (now - startRawMs >= Theme.SPRINT_MAX_MS) {
            abort(TOO_LONG);
        }
    }

    // ---- outputs

    /** The running clock (ms from the start), with the update gap U still at its floor until the run has edges. */
    double elapsedMs(long now) {
        if (state == RUNNING) {
            return now - startMs();
        }
        return state == DONE && result != null ? result.timeMs : 0;
    }

    /** The word for the state; empty while the clock or the result speaks. */
    String word(long now) {
        switch (state) {
            case WAITING:
                if (noSpeed) {
                    return "Speed lost";
                }
                if (!idleOk(lastValue) && haveRead) {
                    if (lost) {
                        return measure.standing() ? "Speed lost, stop to re-arm" : "Speed lost, slow below " + measure.armBelow() + " to re-arm";
                    }
                    return measure.standing() ? "Slow down to 0" : "Slow down below " + measure.armBelow();
                }
                return measure.standing() && !gearFresh(now) ? "Put it in D" : "";
            case ARMED:
                return lost ? "Speed lost, re-armed" : "Ready";
            case LIGHTS:
                return lightsOut(now) ? "Go" : lost ? "Speed lost, re-armed" : "Ready";
            case STOPPED:
                return stoppedWord();
            default:
                return "";
        }
    }

    private String stoppedWord() {
        switch (cause) {
            case LIFTED:
                return "Stopped: lifted";
            case NO_SPEED:
                return "Stopped: no speed from the car";
            case GEAR:
                return "Stopped: gear";
            case PAGE_LEFT:
                return "Stopped: left the page";
            case DRIVE_ENDED:
                return "Stopped: drive ended";
            case TOO_LONG:
                return "Stopped: too long";
            case TOO_SLOW:
                return "Too slow";
            default:
                return "Stopped";
        }
    }

    /**
     * The time of the start (ms): T1, the middle of the launch read's interval moved back for a jump over 1 km/h, kept inside that interval and not later than
     * the line's 1 km/h point (so no crossing is below 0); or T2, the crossing of the start speed.
     */
    double startMs() {
        if (rolling || startSpeed <= 1) {
            return startRawMs;
        }
        double t1 = startRawMs - (startSpeed - 1) / startSpeed * updateMs();
        return Math.min(Math.max(startLoMs, t1), startLoMs + (startHiMs - startLoMs) / startSpeed);
    }

    /** U (T5): the larger of the run's tenth-percentile edge gap and the Theme floor. */
    double updateMs() {
        List<Double> edgeGaps = new ArrayList<>();
        for (int i = runFrom + 1; i < edges.size(); i++) {
            edgeGaps.add(edges.get(i)[0] - edges.get(i - 1)[0]);
        }
        return Math.max(Theme.SPRINT_U_FLOOR_MS, percentile(edgeGaps, Theme.SPRINT_U_PCT));
    }

    /** s (T6): the ninetieth-percentile read gap measured in the run. */
    double spreadMs() {
        return percentile(gaps, Theme.SPRINT_S_PCT);
    }

    /** The elapsed time of a split (ms from the start). */
    double splitMs(Split s) {
        return s.crossMs - startMs();
    }

    // ---- inside

    private boolean idleOk(double v) {
        if (Double.isNaN(v)) {
            return false;
        }
        return measure.standing() ? v == 0 : v <= measure.startKmh() - Theme.SPRINT_ROLL_BELOW_KMH;
    }

    private boolean gearFresh(long now) {
        return gear == GEAR_D && now - gearMs <= Theme.SPRINT_GEAR_FRESH_MS;
    }

    private boolean launched(double v) {
        return measure.standing() ? v > 0 : v >= measure.startKmh();
    }

    private void idle(long now, double v) {
        if (!idleOk(v)) {
            windowOpen = false;
            return;
        }
        if (!windowOpen) {
            windowOpen = true;
            zeroSinceMs = now;
        }
        long need = measure.standing() ? Theme.SPRINT_ARM_STANDING_MS : Theme.SPRINT_ARM_ROLLING_MS;
        if (now - zeroSinceMs >= need && (!measure.standing() || gearFresh(now))) {
            arm(now);
        }
    }

    private void arm(long now) {
        if (held) {
            state = WAITING;
            windowOpen = false;
            return;
        }
        if (state == STOPPED) {
            splits.clear();
        }
        state = ARMED;
        cause = CAUSE_NONE;
        lost = false;
        armedMs = now;
    }

    /** A run begins on the read that moved the car (standing) or reached the start speed (rolling). */
    private void begin(long now, double v, double gap, double edgeMs) {
        jump = state == LIGHTS && now < goMs;
        lost = false;
        rolling = !measure.standing();
        result = null;
        splits.clear();
        gaps.clear();
        gaps.add(gap);
        startGapMs = gap;
        startSpeed = v;
        startRawMs = edgeMs;
        startLoMs = loMs;
        startHiMs = now;
        if (rolling) {
            startRawMs = crossing(measure.startKmh());
        }
        runFrom = edges.size() - 1;
        peak = v;
        peakMs = now;
        state = RUNNING;
    }

    /** SP15: the straight line between the last read below the speed and the read at or above it (the two latest reads); a crossing never spans a gap. */
    private double crossing(double speed) {
        if (loV >= speed) {
            return loMs;
        }
        return loMs + (speed - loV) / (lastValue - loV) * (lastGoodMs - loMs);
    }

    private void running(long now, double v, double gap, boolean addGap) {
        if (addGap) {
            gaps.add(gap);
        }
        if (v > peak) {
            peak = v;
            peakMs = now;
        }
        for (int s : splitSpeeds) {
            if (v >= measure.toKmh(s) && !reached(s)) {
                splits.add(new Split(s, crossing(measure.toKmh(s)), gap));
            }
        }
        if (v >= measure.endKmh()) {
            finish(gap);
        } else if (measure.standing() && v == 0 && peak < Theme.SPRINT_CREEP_KMH) {
            clearRun();
            if (held) {
                state = WAITING;
                windowOpen = false;
            } else {
                state = ARMED;
                armedMs = now;
            }
        } else if (rolling && v < measure.startKmh()) {
            abort(TOO_SLOW);
        } else if (v <= peak - Theme.SPRINT_DROP_KMH) {
            abort(LIFTED);
        }
    }

    private boolean reached(int speed) {
        for (Split s : splits) {
            if (s.speed == speed) {
                return true;
            }
        }
        return false;
    }

    private void finish(double endGap) {
        double end = crossing(measure.endKmh());
        result = new SprintResult(measure, end - startMs(), accuracy(endGap), jump);
        storeSplits();
        stored.add(result);
        state = DONE;
        cause = CAUSE_NONE;
    }

    private double accuracy(double endGap) {
        return updateMs() + Math.max(spreadMs(), Math.max(startGapMs, endGap));
    }

    /** Q5: a split that is itself a preset (standing or rolling) of the same unit counts as a result of its own. */
    private void storeSplits() {
        for (Split s : splits) {
            if (SprintMeasure.isPreset(measure.start, s.speed, measure.unit)) {
                stored.add(new SprintResult(measureOf(s.speed), s.crossMs - startMs(), accuracy(s.gapMs), jump));
            }
        }
    }

    private SprintMeasure measureOf(int end) {
        for (SprintMeasure m : SprintMeasure.presets()) {
            if (m.start == measure.start && m.end == end && m.unit == measure.unit) {
                return m;
            }
        }
        return measure;
    }

    private void abort(int why) {
        cause = why;
        lost = false;
        if (state == RUNNING) {
            storeSplits();
        }
        state = STOPPED;
        windowOpen = false;
    }

    private void clearRun() {
        splits.clear();
        gaps.clear();
        edges.clear();
        peak = 0;
    }

    /** Half a second without a good read ends a run in progress. */
    private void gapRule(long now) {
        if (state == RUNNING && haveRead && now - lastGoodMs >= Theme.SPRINT_FAIL_MS) {
            abort(NO_SPEED);
        }
    }

    /** Nearest-rank percentile; 0 for no values. */
    static double percentile(List<Double> values, int pct) {
        if (values.isEmpty()) {
            return 0;
        }
        Double[] a = values.toArray(new Double[0]);
        Arrays.sort(a);
        int idx = (int) Math.ceil(pct * a.length / (double) Theme.PERCENT) - 1;
        return a[Math.max(0, Math.min(a.length - 1, idx))];
    }
}
