package com.zkerhub.link.readings;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * The Every value step (zeekr-hud-speed-limit-research R7, R7a, R7b): a drive step that needs no touch once it has started. One
 * scheduler thread reads every id of the catalogue (named, and the unnamed slots the unnamed scan already walks), whether or not it
 * answered while parked, by the allowed getters, round after round with no catch-up and no size limit. The car's own apps come first:
 * the thread reads for {@link #WORK_MS}, then rests as long again (half the time at most); if the median read time of a minute rises
 * above twice the first minute's it rests three times as long (a quarter) for the rest of the drive. The speed (0x00100100, m/s) is read
 * every {@link #SPEED_MS} whatever the round does. Writes: one snapshot of the first round (its own budget), then changes only, each
 * with the speed at that moment. Reads only, through {@link Source}; nothing here can change the car.
 * Known limit (R7c): {@link EcarxReader#functionZones} returns no zones both when a function has none and when its call failed, so a failed
 * zones call reads as "no zones" (only a refusal or a throw from the source itself is noted as a failure).
 */
final class EveryValue {
    static final String STEP_ID = "everyValue";
    /** The thread reads for this long, then rests {@link #REST_RATIO} times as long; {@link #BACKOFF_RATIO} after a back-off. */
    static final long WORK_MS = 100;
    static final int REST_RATIO = 1;
    static final int BACKOFF_RATIO = 3;
    static final long SPEED_MS = 1000;
    /** A speed read that starts more than this after its time is late, with its cause. */
    static final long LATE_MS = 50;
    /** A read slower than this is noted. */
    static final long SLOW_MS = 50;
    static final long SUPPORT_MS = 60_000;
    static final long SUMMARY_MS = 10_000;
    static final long MINUTE_MS = 60_000;
    /** One note per kind (or id) per this long; the rest are counted. */
    static final long NOTE_MS = 60_000;
    /** The back-off rule never fires on medians this small, in microseconds (a first minute of zero would make any read "twice"). */
    static final long BACKOFF_FLOOR_US = 200;
    /** The changes' caps (as the Regen sweep's) and the snapshot's own budget. */
    static final int MAX_RECORDS = 60_000;
    static final long MAX_BYTES = 8L * 1024 * 1024;
    static final long SNAPSHOT_MAX_BYTES = 4L * 1024 * 1024;
    static final int SNAPSHOT_CHUNK = 100;
    static final int RECORD_OVERHEAD = 160;
    /** The other budgets: speed lines, notes, 10 s summaries, minute lines, passenger marks. */
    static final int MAX_SPEED_LINES = 2000;
    static final int MAX_NOTES = 2000;
    static final int MAX_SUMMARIES = 400;
    static final int MAX_MINUTES = 60;
    static final int MAX_MARKS = 200;
    /** Round lines: past this many only the summaries and the minute lines carry the round length. */
    static final int MAX_ROUND_LINES = 500;
    static final int SAMPLE = 2048;

    static final String BEFORE = "probe:everyBefore";
    static final String HEADER = "probe:everyHeader";
    static final String SPEED = "probe:everySpeed";
    static final String SUMMARY = "probe:everySummary";
    static final String MINUTE = "probe:everyMinute";
    static final String SNAPSHOT = "probe:everySnapshot";
    static final String SNAPSHOT_CAP = "probe:everySnapshotCap";
    static final String CAP = "probe:everyCap";
    static final String NOTE = "probe:everyNote";
    static final String BACKOFF = "probe:everyBackoff";
    static final String MARK = "probe:everyMark";
    static final String ROUND = "probe:everyRound";
    static final String END = "probe:everyEnd";
    static final String ERROR = "probe:everyError";
    static final String SIGN_SEEN = "Sign seen";

    /** What the thread may ask of the car: one value, one support answer, one zone list. */
    interface Source {
        EcarxReader.Reading read(VehicleSignals.Signal s);

        EcarxReader.Reading supported(boolean sensor, int id);

        int[] zones(int id);
    }

    /* ------------------------------------------------------------------ the id list */

    /** One id: a named reading, or an unnamed slot next to the named ones (the unnamed scan's rule). */
    static final class Target {
        final int id;
        final boolean sensor;
        final String name;
        /** Scheduler thread only: when the support question is next asked, and what it last said (-1 not yet, 0 no, 1 yes). */
        long nextSupportAt;
        int supported = -1;

        Target(int id, boolean sensor, String name) {
            this.id = id;
            this.sensor = sensor;
            this.name = name;
        }

        boolean unnamed() {
            return NavSweep.UNNAMED_KEY.equals(name);
        }
    }

    /** The ids chosen at the start. */
    static final class Plan {
        final List<Target> targets = new ArrayList<>();
        int named;
        int unnamed;

        int idCount() {
            return targets.size();
        }

        /** Reads of one round while every id says "supported" (zones come on top). */
        int readsPerRoundMax() {
            return targets.size() * 2;
        }

        /** Reads of one round while no id does: the first getter of each. */
        int readsPerRoundMin() {
            return targets.size();
        }
    }

    /**
     * Every listed reading id ({@code listed} rows are {name, id, isSensor}; private-looking names are left out here too), then the
     * unnamed slots of UnnamedScan's rule: items from 0x01 up to the highest named item of the group plus 0x10 that no constant
     * names, function groups and sensor groups each. No id is dropped for size.
     */
    static Plan plan(List<Object[]> listed, UnnamedScan.Named named) {
        Plan plan = new Plan();
        Set<String> seen = new HashSet<>();
        for (Object[] row : listed) {
            String name = (String) row[0];
            int id = (Integer) row[1];
            boolean sensor = (Boolean) row[2];
            if (Probes.isPrivateConstant(name.substring(name.indexOf('.') + 1))) {
                continue;
            }
            if (seen.add((sensor ? "s" : "f") + id)) {
                plan.targets.add(new Target(id, sensor, name));
                plan.named++;
            }
        }
        Set<Integer> namedItems = new HashSet<>();
        for (int id : named.all) {
            namedItems.add(id >>> 8);
        }
        for (int id : named.functions) {
            namedItems.add(id >>> 8);
        }
        for (int id : named.sensors) {
            namedItems.add(id >>> 8);
        }
        for (int kind = 0; kind < 2; kind++) {
            boolean sensor = kind == 1;
            for (Map.Entry<Integer, Integer> g : UnnamedScan.groupsOf(sensor ? named.sensors : named.functions).entrySet()) {
                for (int item = 1; item <= UnnamedScan.lastItem(g.getValue()); item++) {
                    int id = (g.getKey() << 16) | (item << 8);
                    if (!namedItems.contains(id >>> 8) && seen.add((sensor ? "s" : "f") + id)) {
                        plan.targets.add(new Target(id, sensor, NavSweep.UNNAMED_KEY));
                        plan.unnamed++;
                    }
                }
            }
        }
        return plan;
    }

    /* ------------------------------------------------------------------ pure parts */

    private static final Pattern DECIMAL = Pattern.compile("-?\\d+(\\.\\d+)?");

    /** A value in the form it is compared in: numbers by value ("16.67" = "16.670", "-0" = "0"), anything else as cleaned. */
    static String canon(String cleaned) {
        if (!DECIMAL.matcher(cleaned).matches()) {
            return cleaned;
        }
        boolean negative = cleaned.charAt(0) == '-';
        String digits = negative ? cleaned.substring(1) : cleaned;
        int dot = digits.indexOf('.');
        String whole = dot < 0 ? digits : digits.substring(0, dot);
        String fraction = dot < 0 ? "" : digits.substring(dot + 1);
        int w = 0;
        while (w < whole.length() - 1 && whole.charAt(w) == '0') {
            w++;
        }
        int f = fraction.length();
        while (f > 0 && fraction.charAt(f - 1) == '0') {
            f--;
        }
        whole = whole.substring(w);
        fraction = fraction.substring(0, f);
        boolean zero = "0".equals(whole) && fraction.isEmpty();
        return (negative && !zero ? "-" : "") + whole + (fraction.isEmpty() ? "" : "." + fraction);
    }

    /* ------------------------------------------------------------------ the run */

    /** One value read: a signal and the capture key it goes under. */
    private static final class Task {
        final Target target;
        final VehicleSignals.Signal signal;
        final String key;
        final boolean primary;

        Task(Target target, VehicleSignals.Signal signal, boolean primary) {
            this.target = target;
            this.signal = signal;
            this.key = signal.endpoint();
            this.primary = primary;
        }
    }

    /** What a key last said: the text written, and the form it is compared in. */
    private static final class Seen {
        String text;
        String canon;
    }

    /** Counts of one stretch. Used under {@code stats} only. */
    private static final class Counts {
        int reads;
        int supportAsks;
        int zoneAsks;
        int changes;
        int failures;
        int slow;
        int threw;
        int speedReads;
        int speedFailures;
        int speedLate;
        int speedSkipped;
        long busyMs;

        void add(Counts o) {
            reads += o.reads;
            supportAsks += o.supportAsks;
            zoneAsks += o.zoneAsks;
            changes += o.changes;
            failures += o.failures;
            slow += o.slow;
            threw += o.threw;
            speedReads += o.speedReads;
            speedFailures += o.speedFailures;
            speedLate += o.speedLate;
            speedSkipped += o.speedSkipped;
            busyMs += o.busyMs;
        }
    }

    private final Capture capture;
    private final GuidedSession.Clock wall;
    private final GuidedSession.Clock mono;
    private final String stepId;
    private final Source src;
    private final Plan plan;
    private final String before;
    private final NavSweep.Scheduler scheduler;
    private final NavSweep.Host host;
    private final long limitMs;
    private final int maxRecords;
    private final long maxBytes;
    private final long snapshotMaxBytes;
    private final VehicleSignals.Signal speedSignal = new VehicleSignals.Signal("speed", VehicleSignals.Kind.SENSOR_VALUE, CarSensors.SPEED, 0, "speed");
    private long startedAt;

    /** Written on the scheduler's thread; writeEnd reads these from the session's thread, so they are volatile. */
    private volatile long baseMono;
    private volatile long windowStart;

    /** Used on the scheduler's thread only. */
    private boolean inWork;
    private long workStart;
    private long nextWorkAt;
    private int ratio = REST_RATIO;
    private long speedDue;
    private long lastReadEnd;
    private double lastKmh = Double.NaN;
    private long lastKmhAt;
    private long nextSummaryAt;
    private long minuteEnd;
    private int minuteNo;
    private final long[] sample = new long[SAMPLE];
    private int sampleN;
    private long firstMedianUs = -1;
    private boolean backedOff;
    private long seed = 12345;
    private final Map<String, Seen> last = new HashMap<>();
    private final List<Task> work = new ArrayList<>();
    private final Set<String> taskKeys = new HashSet<>();
    private int cursor;
    private long roundStart;
    private int roundReads;
    private int supportCursor;
    private boolean lastWasQuestion;
    private final List<Target> pendingZones = new ArrayList<>();
    private final Map<String, Long> noteAt = new HashMap<>();
    private final List<String[]> pending = new ArrayList<>();
    private final TreeMap<String, String> snapPending = new TreeMap<>();
    private final List<String> speedPending = new ArrayList<>();
    private final List<Long> speedPendingAt = new ArrayList<>();
    private int snapChunks;

    /** Shared with the screen and the end line; held for a moment, never while reading or while asking the host. */
    private final Object stats = new Object();
    private boolean closed;
    private boolean ended;
    private Counts win = new Counts();
    private final Counts tot = new Counts();
    private final Counts minuteCounts = new Counts();
    private int records;
    private long bytes;
    private int dropped;
    private boolean capped;
    private long snapBytes;
    private int snapKeys;
    private int snapDropped;
    private boolean snapCapped;
    private boolean snapshotDone;
    private int rounds;
    private long lastRoundMs;
    private long maxRoundMs;
    private int notes;
    private int notesSuppressed;
    private int summaries;
    private int speedLines;
    private int speedLinesDropped;
    private int minutes;
    private int marks;
    private int roundLines;
    private int roundLinesDropped;

    EveryValue(Capture capture, GuidedSession.Clock wall, GuidedSession.Clock mono, String stepId, Source src, Plan plan, String before,
            long limitMs, NavSweep.Scheduler scheduler, NavSweep.Host host) {
        this(capture, wall, mono, stepId, src, plan, before, limitMs, scheduler, host, MAX_RECORDS, MAX_BYTES, SNAPSHOT_MAX_BYTES);
    }

    /** As above with the caps given (tests only: the real ones are the constants above). */
    EveryValue(Capture capture, GuidedSession.Clock wall, GuidedSession.Clock mono, String stepId, Source src, Plan plan, String before,
            long limitMs, NavSweep.Scheduler scheduler, NavSweep.Host host, int maxRecords, long maxBytes, long snapshotMaxBytes) {
        this.capture = capture;
        this.wall = wall;
        this.mono = mono;
        this.stepId = stepId;
        this.src = src;
        this.plan = plan;
        this.before = before;
        this.limitMs = limitMs;
        this.maxRecords = maxRecords;
        this.maxBytes = maxBytes;
        this.snapshotMaxBytes = snapshotMaxBytes;
        this.scheduler = scheduler;
        this.host = host;
        this.startedAt = wall.now();
        for (Target t : plan.targets) {
            if (t.sensor) {
                addTask(t, VehicleSignals.Kind.SENSOR_EVENT, 0, true);
                addTask(t, VehicleSignals.Kind.SENSOR_VALUE, 0, false);
            } else {
                addTask(t, VehicleSignals.Kind.FUNCTION, 0, true);
                addTask(t, VehicleSignals.Kind.CUSTOMIZE, EcarxReader.ZONE_GLOBAL, false);
            }
        }
    }

    private void addTask(Target t, VehicleSignals.Kind kind, int zone, boolean primary) {
        Task task = new Task(t, new VehicleSignals.Signal(t.name, kind, t.id, zone, t.name), primary);
        if (taskKeys.add(task.key)) {
            work.add(task);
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

    int rounds() {
        synchronized (stats) {
            return rounds;
        }
    }

    long lastRoundMs() {
        synchronized (stats) {
            return lastRoundMs;
        }
    }

    /** The line the screen shows under the readings while it runs. */
    String liveText() {
        synchronized (stats) {
            if (win.reads + tot.reads == 0) {
                return "Starting… " + plan.idCount() + " ids chosen.";
            }
            return String.format(Locale.US, "Every value: %d ids · round %d%s · %d changes written", plan.idCount(), rounds,
                    rounds == 0 ? "" : " (" + lastRoundMs / 1000 + " s)", records);
        }
    }

    /** The before answer and the header, then the first tick, now. Called once, after the step has started. */
    void begin() {
        startedAt = wall.now();
        baseMono = mono.now();
        roundStart = baseMono;
        windowStart = baseMono;
        nextSummaryAt = baseMono + SUMMARY_MS;
        minuteEnd = baseMono + MINUTE_MS;
        nextWorkAt = baseMono;
        speedDue = baseMono;
        int n = plan.targets.size();
        for (int i = 0; i < n; i++) {
            plan.targets.get(i).nextSupportAt = baseMono + i * SUPPORT_MS / n;
        }
        final String beforeText = Json.obj().put("question", GuidedSession.SIGN_BEFORE_QUESTION).put("answer", before).toString();
        final String header = headerText();
        if (!host.whileRunning(new Runnable() {
            @Override
            public void run() {
                long at = wall.now();
                capture.read(at, BEFORE, stepId, at - startedAt, null, beforeText);
                capture.read(at, HEADER, stepId, at - startedAt, null, header);
            }
        })) {
            close();
            return;
        }
        schedule(0);
    }

    private void schedule(long delay) {
        scheduler.run(delay, new Runnable() {
            @Override
            public void run() {
                try {
                    tick();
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
            // the step closes whatever the host did
        }
        close();
    }

    private boolean isClosed() {
        synchronized (stats) {
            return closed;
        }
    }

    private boolean over() {
        return isClosed() || host.over();
    }

    private String headerText() {
        return Json.obj().put("beforeQuestion", GuidedSession.SIGN_BEFORE_QUESTION).put("beforeAnswer", before)
                .put("limitMs", limitMs).put("idCount", plan.idCount()).put("namedIds", plan.named).put("unnamedIds", plan.unnamed)
                .put("readsPerRoundMin", plan.readsPerRoundMin())
                .put("readsPerRoundMax", plan.readsPerRoundMax())
                .put("readsPerRoundNote", "min while no id says supported (the first getter of each); max when all do; zones come on top")
                .put("noIdLimit", true)
                .put("zonesKnownLimit", "a zones call that fails inside the car's reader reads as no zones")
                .put("workMs", WORK_MS).put("restRatio", REST_RATIO).put("backoffRatio", BACKOFF_RATIO)
                .put("backoffRule", "median read time of a minute above twice the first minute's (floor " + BACKOFF_FLOOR_US + " us)")
                .put("speed", "sensorValue " + VehicleSignals.hex(CarSensors.SPEED) + " in m/s, read every " + SPEED_MS + " ms, written as km/h")
                .put("supportMs", SUPPORT_MS).put("summaryMs", SUMMARY_MS)
                .put("changeFormat", "after = {value, kmh, kmhAt}: the speed at that moment and when it was read; before = the earlier value")
                .put("snapshot", "the first value of each key read in the first round, in chunks of " + SNAPSHOT_CHUNK + ", then changes only")
                .put("maxRecords", maxRecords).put("maxBytes", maxBytes).put("snapshotMaxBytes", snapshotMaxBytes)
                .put("maxSpeedLines", MAX_SPEED_LINES).put("maxNotes", MAX_NOTES).put("maxSummaries", MAX_SUMMARIES)
                .put("maxMinuteLines", MAX_MINUTES).put("maxMarks", MAX_MARKS).put("maxRoundLines", MAX_ROUND_LINES).toString();
    }

    /* ------------------------------------------------------------------ one tick */

    private void tick() {
        if (over()) {
            close();
            return;
        }
        long now = mono.now();
        if (now >= minuteEnd) {
            minuteEnded(now);
        }
        if (now >= nextSummaryAt) {
            summarise(now);
        }
        if (now >= nextWorkAt) {
            inWork = true;
            workStart = now;
            while (true) {
                if (over()) {
                    close();
                    return;
                }
                long t = mono.now();
                if (t >= speedDue) {
                    readSpeed(t);
                    continue;
                }
                if (t - workStart >= WORK_MS || !readOne(t)) {
                    break;
                }
                if (pending.size() >= 200 && !flush()) {
                    close();
                    return;
                }
            }
            long end = mono.now();
            long len = end - workStart;
            synchronized (stats) {
                win.busyMs += len;
            }
            inWork = false;
            nextWorkAt = end + Math.max(len, WORK_MS) * ratio;
        } else if (mono.now() >= speedDue) {
            readSpeed(mono.now());
        }
        if (!flush()) {
            close();
            return;
        }
        long after = mono.now();
        schedule(Math.max(0, Math.min(nextWorkAt, speedDue) - after));
    }

    /* ------------------------------------------------------------------ the speed */

    /** The speed, read every second whatever the round does; its lateness is logged with the cause. */
    private void readSpeed(long start) {
        long due = speedDue;
        long late = start - due;
        String cause = late > LATE_MS ? (lastReadEnd > due ? "round read" : "scheduler") : null;
        EcarxReader.Reading r;
        try {
            r = src.read(speedSignal);
        } catch (ReflectGate.Refusal e) {
            throw e;
        } catch (Throwable t) {
            r = new EcarxReader.Reading(null, EcarxReader.describe(t), 0);
        }
        long end = mono.now();
        long at = wall.now();
        String bad = null;
        double v = 0;
        if (!r.ok()) {
            bad = "read failed: " + r.text();
        } else {
            try {
                v = Double.parseDouble(r.value.trim());
                if (Double.isNaN(v) || Double.isInfinite(v)) {
                    bad = "not a number: " + r.value;
                }
            } catch (RuntimeException e) {
                bad = "not a number: " + r.value;
            }
        }
        // the next one is one second after this one was due; a slot passed is skipped, never made up
        speedDue = due + SPEED_MS;
        int skipped = 0;
        while (speedDue <= end) {
            speedDue += SPEED_MS;
            skipped++;
        }
        synchronized (stats) {
            win.speedReads++;
            win.speedSkipped += skipped;
            if (cause != null) {
                win.speedLate++;
            }
            if (bad != null) {
                win.speedFailures++;
            }
        }
        if (bad == null) {
            lastKmh = v * SignSpeed.KMH_PER_MPS;
            lastKmhAt = at;
            speedPending.add(String.format(Locale.US, "%.2f", lastKmh));
            speedPendingAt.add(at);
        } else {
            note("speedFailed", bad);
        }
        if (cause != null) {
            note("speedLate:" + cause, "speed read came " + late + " ms after its time, cause " + cause);
        }
    }

    private String kmhText() {
        return Double.isNaN(lastKmh) ? null : String.format(Locale.US, "%.2f", lastKmh);
    }

    /** "Sign seen" from a passenger: a time stamp and the speed at that moment, nothing else; never ends the step. */
    String mark(String label) {
        synchronized (stats) {
            if (closed || ended) {
                return "Not recorded: the step is over.";
            }
            if (marks >= MAX_MARKS) {
                return "Not recorded: too many marks.";
            }
            marks++;
        }
        final String kmh = kmhText();
        final long kmhAt = lastKmhAt;
        final String text = label;
        final boolean ok = host.whileRunning(new Runnable() {
            @Override
            public void run() {
                long at = wall.now();
                capture.read(at, MARK, stepId, at - startedAt, null,
                        Json.obj().put("label", text).put("kmh", kmh).put("kmhAt", kmhAt).toString());
            }
        });
        return ok ? "Marked: " + label : "Not recorded: the step is over.";
    }

    /* ------------------------------------------------------------------ one read of the round */

    /**
     * At most one read: a zone list that is due, else a support question that is due, else the next value; but never two questions
     * in a row, so a large plan whose questions fill the time still makes its round. False if nothing is left.
     */
    private boolean readOne(long now) {
        boolean questionNext = !lastWasQuestion;
        lastWasQuestion = false;
        if (questionNext && !pendingZones.isEmpty()) {
            lastWasQuestion = true;
            askZones(pendingZones.remove(0));
            return true;
        }
        int n = plan.targets.size();
        if (questionNext && n > 0) {
            Target t = plan.targets.get(supportCursor);
            if (t.nextSupportAt <= now) {
                lastWasQuestion = true;
                supportCursor = (supportCursor + 1) % n;
                askSupport(t, now);
                return true;
            }
        }
        int size = work.size();
        for (int k = 0; k < size; k++) {
            if (cursor >= work.size()) {
                cursor = 0;
                roundEnded(mono.now());
            }
            Task task = work.get(cursor++);
            // an id that does not say "supported" is read once per round by its first getter only
            if (task.primary || task.target.supported == 1) {
                readTask(task);
                if (cursor >= work.size()) {
                    cursor = 0;
                    roundEnded(mono.now());
                }
                return true;
            }
        }
        return false;
    }

    private void readTask(Task task) {
        long t0 = mono.now();
        EcarxReader.Reading r;
        try {
            r = src.read(task.signal);
        } catch (ReflectGate.Refusal e) {
            throw e;
        } catch (Throwable t) {
            r = new EcarxReader.Reading(null, EcarxReader.describe(t), 0);
            threw(task.key, r.text());
        }
        long took = timed(r, t0);
        synchronized (stats) {
            win.reads++;
            if (!r.ok()) {
                win.failures++;
            }
        }
        roundReads++;
        slowCheck(task.key, took);
        observe(task.key, task.target.unnamed(), r.text());
    }

    private void askSupport(Target t, long now) {
        long t0 = mono.now();
        String key = "ecarx:" + (t.sensor ? "sensorSupported:" : "functionSupported:") + VehicleSignals.hex(t.id);
        EcarxReader.Reading r;
        try {
            r = src.supported(t.sensor, t.id);
        } catch (ReflectGate.Refusal e) {
            throw e;
        } catch (Throwable e) {
            r = new EcarxReader.Reading(null, EcarxReader.describe(e), 0);
            threw(key, r.text());
        }
        long took = timed(r, t0);
        synchronized (stats) {
            win.supportAsks++;
        }
        slowCheck(key, took);
        t.nextSupportAt = Math.max(t.nextSupportAt + SUPPORT_MS, now);
        observe(key, false, r.text());
        boolean says = EcarxReader.saysSupported(r);
        // a function that starts to say yes (at the start, or mid-drive) has its zones asked again
        if (says && t.supported != 1 && !t.sensor) {
            pendingZones.add(t);
        }
        t.supported = says ? 1 : 0;
    }

    private void askZones(Target t) {
        long t0 = mono.now();
        String key = "ecarx:zones:" + VehicleSignals.hex(t.id);
        int[] zones = null;
        String text;
        try {
            zones = src.zones(t.id);
            StringBuilder sb = new StringBuilder();
            for (int z : zones) {
                sb.append(sb.length() == 0 ? "" : ",").append(VehicleSignals.hex(z));
            }
            text = sb.toString();
        } catch (ReflectGate.Refusal e) {
            throw e;
        } catch (Throwable e) {
            // a throw from the source is a failure, asked again at the next support answer; the car's own reader turns its failures into no zones (header)
            text = "!" + EcarxReader.describe(e);
            threw(key, text);
            t.supported = 0;
        }
        long took = mono.now() - t0;
        recordTime(took * 1000);
        synchronized (stats) {
            win.zoneAsks++;
            if (zones == null) {
                win.failures++;
            }
        }
        slowCheck(key, took);
        observe(key, false, text);
        if (zones != null) {
            for (int z : zones) {
                addTask(t, VehicleSignals.Kind.FUNCTION_ZONE, z, false);
            }
        }
    }

    /** The read's time in microseconds: the reader's own if it gave one, else the clock's; kept for the minute. Returns ms. */
    private long timed(EcarxReader.Reading r, long t0) {
        long end = mono.now();
        lastReadEnd = end;
        long ms = end - t0;
        recordTime(r.micros > 0 ? r.micros : ms * 1000);
        return ms;
    }

    private void recordTime(long us) {
        if (sampleN < SAMPLE) {
            sample[sampleN] = us;
        } else {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            long j = (seed >>> 33) % (sampleN + 1);
            if (j < SAMPLE) {
                sample[(int) j] = us;
            }
        }
        sampleN++;
    }

    private void threw(String key, String text) {
        synchronized (stats) {
            win.threw++;
        }
        note("threw:" + key, "read threw: " + text);
    }

    private void slowCheck(String key, long took) {
        if (took > SLOW_MS) {
            synchronized (stats) {
                win.slow++;
            }
            note("slow:" + key, "read took " + took + " ms");
        }
    }

    /** One line per kind (or id) per {@link #NOTE_MS}, at most {@link #MAX_NOTES}; the rest are counted. */
    private void note(String kind, String text) {
        long now = mono.now();
        synchronized (stats) {
            Long prev = noteAt.get(kind);
            if (prev != null && now - prev < NOTE_MS || notes >= MAX_NOTES) {
                notesSuppressed++;
                return;
            }
            noteAt.put(kind, now);
            notes++;
        }
        final String line = Json.obj().put("kind", kind).put("text", text).toString();
        host.whileRunning(new Runnable() {
            @Override
            public void run() {
                long at = wall.now();
                capture.read(at, NOTE, stepId, at - startedAt, null, line);
            }
        });
    }

    /* ------------------------------------------------------------------ values and changes */

    /** The first value of a key goes in the snapshot (first round) or is a change; later only a different number or text is a change. */
    private void observe(String key, boolean unnamed, String text) {
        String cleaned = NavSweep.clean(unnamed, text);
        String canon = canon(cleaned);
        Seen s = last.get(key);
        if (s == null) {
            s = new Seen();
            s.text = cleaned;
            s.canon = canon;
            last.put(key, s);
            if (!snapshotDone) {
                snapPending.put(key, cleaned);
            } else {
                change(key, null, cleaned);
            }
            return;
        }
        if (s.canon.equals(canon)) {
            return;
        }
        String prev = s.text;
        s.text = cleaned;
        s.canon = canon;
        change(key, prev, cleaned);
    }

    private void change(String key, String prev, String value) {
        synchronized (stats) {
            win.changes++;
        }
        String after = Json.obj().put("value", value).put("kmh", kmhText()).put("kmhAt", lastKmhAt == 0 ? null : (Object) lastKmhAt).toString();
        pending.add(new String[] {key, prev, after, value});
    }

    /** The end of one round: its real length is kept and written. */
    private void roundEnded(long now) {
        long len = now - roundStart;
        final int reads = roundReads;
        roundStart = now;
        roundReads = 0;
        synchronized (stats) {
            rounds++;
            lastRoundMs = len;
            maxRoundMs = Math.max(maxRoundMs, len);
            snapshotDone = true;
            if (roundLines >= MAX_ROUND_LINES) {
                roundLinesDropped++;
                return;
            }
            roundLines++;
        }
        final String line = Json.obj().put("round", rounds).put("roundMs", len).put("reads", reads).put("ids", plan.idCount()).toString();
        host.whileRunning(new Runnable() {
            @Override
            public void run() {
                long at = wall.now();
                capture.read(at, ROUND, stepId, at - startedAt, null, line);
            }
        });
    }

    /** Writes the waiting speed lines, snapshot chunks and changes; false if the step is over. Past a cap nothing more is written. */
    private boolean flush() {
        if (pending.isEmpty() && speedPending.isEmpty() && (snapPending.isEmpty() || !snapshotDone && snapPending.size() < SNAPSHOT_CHUNK)) {
            return true;
        }
        final List<String[]> out = new ArrayList<>(pending);
        pending.clear();
        final List<String> speeds = new ArrayList<>(speedPending);
        final List<Long> speedAts = new ArrayList<>(speedPendingAt);
        speedPending.clear();
        speedPendingAt.clear();
        final List<String> snapKeyList = new ArrayList<>();
        final List<String> snapValueList = new ArrayList<>();
        boolean take = snapshotDone || snapPending.size() >= SNAPSHOT_CHUNK;
        if (take) {
            for (Map.Entry<String, String> e : snapPending.entrySet()) {
                snapKeyList.add(e.getKey());
                snapValueList.add(e.getValue());
            }
            snapPending.clear();
        }
        return host.whileRunning(new Runnable() {
            @Override
            public void run() {
                long at = wall.now();
                for (int i = 0; i < speeds.size(); i++) {
                    boolean write;
                    synchronized (stats) {
                        write = speedLines < MAX_SPEED_LINES;
                        if (write) {
                            speedLines++;
                        } else {
                            speedLinesDropped++;
                        }
                    }
                    if (write) {
                        capture.read(speedAts.get(i), SPEED, stepId, speedAts.get(i) - startedAt, null, speeds.get(i));
                    }
                }
                writeSnapshot(snapKeyList, snapValueList, at);
                for (String[] c : out) {
                    long size = RECORD_OVERHEAD + c[0].length() + (c[1] == null ? 0 : c[1].length()) + c[2].length();
                    boolean say = false;
                    synchronized (stats) {
                        if (records >= maxRecords || bytes + size > maxBytes) {
                            dropped++;
                            say = !capped;
                            capped = true;
                        } else {
                            records++;
                            bytes += size;
                            capture.read(at, c[0], stepId, at - startedAt, c[1], c[2]);
                            continue;
                        }
                    }
                    if (say) {
                        capture.read(at, CAP, stepId, at - startedAt, null, Json.obj().put("records", records).put("bytes", bytes)
                                .put("maxRecords", maxRecords).put("maxBytes", maxBytes)
                                .put("text", "changes stop here; speed and summaries go on").toString());
                    }
                }
            }
        });
    }

    /** The snapshot in chunks, within its own budget (never the changes'); one line says where it stopped. Under the host's lock. */
    private void writeSnapshot(List<String> keys, List<String> vals, long at) {
        for (int from = 0; from < keys.size(); from += SNAPSHOT_CHUNK) {
            int to = Math.min(keys.size(), from + SNAPSHOT_CHUNK);
            Json.Obj values = Json.obj();
            long size = RECORD_OVERHEAD;
            for (int i = from; i < to; i++) {
                values.put(keys.get(i), vals.get(i));
                size += keys.get(i).length() + vals.get(i).length() + 6;
            }
            boolean say = false;
            boolean write;
            synchronized (stats) {
                write = !snapCapped && snapBytes + size <= snapshotMaxBytes;
                if (write) {
                    snapBytes += size;
                    snapKeys += to - from;
                } else {
                    snapDropped += to - from;
                    say = !snapCapped;
                    snapCapped = true;
                }
            }
            if (write) {
                capture.read(at, SNAPSHOT, stepId, at - startedAt, null, Json.obj().put("chunk", snapChunks++).put("values", values).toString());
            } else if (say) {
                capture.read(at, SNAPSHOT_CAP, stepId, at - startedAt, null, Json.obj().put("bytes", snapBytes).put("maxBytes", snapshotMaxBytes)
                        .put("text", "snapshot stops here; changes go on").toString());
            }
        }
    }

    /* ------------------------------------------------------------------ minutes and summaries */

    /** The minute's read times (median, 95th percentile, longest) are written; a median above twice the first minute's backs the duty off. */
    private void minuteEnded(long now) {
        int n = Math.min(sampleN, SAMPLE);
        long[] g = new long[n];
        for (int i = 0; i < n; i++) {
            long v = sample[i];
            int j = i;
            while (j > 0 && g[j - 1] > v) {
                g[j] = g[j - 1];
                j--;
            }
            g[j] = v;
        }
        long median = n == 0 ? 0 : g[n / 2];
        long p95 = n == 0 ? 0 : g[Math.min(n - 1, n * 95 / 100)];
        long max = n == 0 ? 0 : g[n - 1];
        int readsInMinute = sampleN;
        sampleN = 0;
        minuteNo++;
        boolean backoffNow = false;
        if (firstMedianUs < 0) {
            firstMedianUs = median;
        } else if (!backedOff && median > BACKOFF_FLOOR_US && median > 2 * firstMedianUs) {
            backedOff = true;
            backoffNow = true;
            ratio = BACKOFF_RATIO;
        }
        minuteEnd += MINUTE_MS;
        while (minuteEnd <= now) {
            minuteEnd += MINUTE_MS;
        }
        final String line;
        final String backoffLine;
        synchronized (stats) {
            boolean room = minutes < MAX_MINUTES;
            minutes++;
            line = room ? Json.obj().put("minute", minuteNo).put("readsTimed", readsInMinute).put("medianUs", median).put("p95Us", p95)
                    .put("maxUs", max).put("firstMinuteMedianUs", firstMedianUs).put("idCount", plan.idCount())
                    .put("readsPerRoundMin", plan.readsPerRoundMin()).put("readsPerRoundMax", plan.readsPerRoundMax())
                    .put("rounds", rounds).put("lastRoundMs", lastRoundMs).put("dutyPercent", backedOff ? 25 : 50).toString() : null;
            backoffLine = backoffNow ? Json.obj().put("minute", minuteNo).put("medianUs", median).put("firstMinuteMedianUs", firstMedianUs)
                    .put("text", "the car's own apps slowed the reads: the duty drops to 25 % for the rest of the drive").toString() : null;
        }
        if (line == null && backoffLine == null) {
            return;
        }
        host.whileRunning(new Runnable() {
            @Override
            public void run() {
                long at = wall.now();
                if (line != null) {
                    capture.read(at, MINUTE, stepId, at - startedAt, null, line);
                }
                if (backoffLine != null) {
                    capture.read(at, BACKOFF, stepId, at - startedAt, null, backoffLine);
                }
            }
        });
    }

    /** The 10 s summary: written through the host, then the window starts again. */
    private void summarise(long now) {
        final String line;
        synchronized (stats) {
            line = summaryLine(now - windowStart);
            tot.add(win);
            win = new Counts();
        }
        windowStart = now;
        nextSummaryAt = now + SUMMARY_MS;
        if (line == null) {
            return;
        }
        host.whileRunning(new Runnable() {
            @Override
            public void run() {
                long at = wall.now();
                capture.read(at, SUMMARY, stepId, at - startedAt, null, line);
            }
        });
    }

    /** The window's summary, or null past the budget. Call under {@code stats}. */
    private String summaryLine(long windowMs) {
        if (summaries >= MAX_SUMMARIES) {
            return null;
        }
        summaries++;
        Counts c = win;
        Json.Obj o = Json.obj().put("windowMs", windowMs).put("reads", c.reads).put("supportAsks", c.supportAsks).put("zoneAsks", c.zoneAsks)
                .put("changes", c.changes).put("failures", c.failures).put("slowReads", c.slow).put("threw", c.threw)
                .put("speedReads", c.speedReads).put("speedFailures", c.speedFailures).put("speedLate", c.speedLate)
                .put("speedSkipped", c.speedSkipped).put("busyMs", c.busyMs)
                .put("idCount", plan.idCount()).put("rounds", rounds).put("lastRoundMs", lastRoundMs).put("records", records)
                .put("dropped", dropped).put("dutyPercent", backedOff ? 25 : 50);
        if (!Double.isNaN(lastKmh)) {
            o.put("lastKmh", String.format(Locale.US, "%.2f", lastKmh));
        }
        return o.toString();
    }

    /**
     * The last window's summary and the end line, once; the session calls it just before the end marker, under its lock, so these are
     * written directly.
     */
    void writeEnd() {
        String windowLine;
        String text;
        long now = mono.now();
        synchronized (stats) {
            if (ended) {
                return;
            }
            ended = true;
            windowLine = win.reads + win.speedReads > 0 ? summaryLine(now - windowStart) : null;
            tot.add(win);
            win = new Counts();
            Counts c = tot;
            text = Json.obj().put("reads", c.reads).put("supportAsks", c.supportAsks).put("zoneAsks", c.zoneAsks).put("changes", c.changes)
                    .put("failures", c.failures).put("slowReads", c.slow).put("threw", c.threw).put("speedReads", c.speedReads)
                    .put("speedFailures", c.speedFailures).put("speedLate", c.speedLate).put("speedSkipped", c.speedSkipped)
                    .put("busyMs", c.busyMs).put("elapsedMs", now - baseMono).put("idCount", plan.idCount()).put("rounds", rounds)
                    .put("lastRoundMs", lastRoundMs).put("maxRoundMs", maxRoundMs).put("records", records).put("bytes", bytes)
                    .put("dropped", dropped).put("capped", capped).put("snapshotKeys", snapKeys).put("snapshotBytes", snapBytes)
                    .put("snapshotDropped", snapDropped).put("snapshotCapped", snapCapped).put("speedLines", speedLines)
                    .put("speedLinesDropped", speedLinesDropped).put("marks", marks).put("roundLinesDropped", roundLinesDropped).put("backedOff", backedOff)
                    .put("notes", notes).put("notesSuppressed", notesSuppressed).toString();
        }
        long at = wall.now();
        if (windowLine != null) {
            capture.read(at, SUMMARY, stepId, at - startedAt, null, windowLine);
        }
        capture.read(at, END, stepId, at - startedAt, null, text);
    }
}
