package com.zkerhub.link.readings;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The Sign and speed step (zeekr-hud-speed-limit-research R6, R6a): a drive step that needs no touch once it has started. One
 * scheduler thread runs fixed {@link #SLOT_MS} slots. In every slot part A reads the car's speed (sensor 0x00100100, m/s) and
 * then, if time is left in the slot, part B makes at most one read of the sign ids: every id of the groups 0x200B, 0x2806, 0x2808,
 * 0x5001 and 0xA000 (items 0x30 to 0x3F), named and unnamed slots, by the allowed getters, plus the car's own "is it supported"
 * answer once per {@link #SUPPORT_MS} per id. A writes a summary every {@link #SUMMARY_MS} and a line for each jump of more than
 * 1 km/h; B writes each id's first value and then only changes. Reads only, through {@link Source}; nothing here can change the car.
 */
final class SignSpeed {
    static final String STEP_ID = "signSpeed";
    /** A reads once per slot; the slots keep their rate whatever a read costs (a slot missed is skipped, never made up). */
    static final long SLOT_MS = 20;
    /** A read that comes more than a slot plus this after the one before is a late one, with its cause. */
    static final long LATE_MS = SLOT_MS / 2;
    static final long SUMMARY_MS = 10_000;
    static final long SUPPORT_MS = 10_000;
    /** One note per kind (or per id) per this long; the rest are counted. */
    static final long NOTE_MS = 60_000;
    /** A jump is a change of more than this between two reads, in km/h (the speed is read in m/s and converted). */
    static final double JUMP_KMH = 1.0;
    /** The speed's own step of 0.27778 m/s is 1.000008 km/h: a jump must clear this much more than {@link #JUMP_KMH} (R7a 3). */
    static final double JUMP_TOLERANCE_KMH = 0.01;
    static final double KMH_PER_MPS = 3.6;
    /** Above this many ids the step refuses to start. */
    static final int MAX_IDS = 400;
    /** B's own caps, as the Regen sweep's: records or bytes, whichever comes first (R6a O3). */
    static final int MAX_RECORDS = 60_000;
    static final long MAX_BYTES = 8L * 1024 * 1024;
    static final int RECORD_OVERHEAD = 160;
    /** A's own budgets: jump lines, notes and summaries. */
    static final int MAX_JUMP_LINES = 500;
    static final int MAX_NOTES = 2000;
    static final int MAX_SUMMARIES = 400;
    /** The groups (the top two bytes of an id) B reads, and the one group limited to items 0x30 to 0x3F. */
    static final int[] GROUPS = {0x200B, 0x2806, 0x2808, 0x5001, 0xA000};
    static final int LIMITED_GROUP = 0xA000;
    static final int LIMITED_FIRST = 0x30;
    static final int LIMITED_LAST = 0x3F;

    static final String BEFORE = "probe:signBefore";
    static final String HEADER = "probe:signHeader";
    static final String SUMMARY = "probe:signSpeed";
    static final String JUMP = "probe:signJump";
    static final String NOTE = "probe:signNote";
    static final String CAP = "probe:signCap";
    static final String SNAPSHOT = "probe:signSnapshot";
    static final String END = "probe:signEnd";
    static final String ERROR = "probe:signError";

    /** What a slot may ask of the car: one value, one support answer, one zone list. */
    interface Source {
        EcarxReader.Reading read(VehicleSignals.Signal s);

        EcarxReader.Reading supported(boolean sensor, int id);

        int[] zones(int id);
    }

    /* ------------------------------------------------------------------ the id list */

    /** One id B reads: a named reading, or an unnamed slot next to the named ones (NavSweep's rule). */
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

        String label() {
            return VehicleSignals.hex(id) + (sensor ? " s " : " f ") + name;
        }
    }

    /** The ids chosen at the start. */
    static final class Plan {
        final List<Target> targets = new ArrayList<>();
        final Set<Integer> ids = new HashSet<>();

        int idCount() {
            return ids.size();
        }

        boolean refused() {
            return ids.size() > MAX_IDS;
        }
    }

    /** True for an id in one of the groups (and, in the limited group, in its item range). */
    static boolean inScope(int id) {
        int group = id >>> 16;
        boolean in = false;
        for (int g : GROUPS) {
            if (g == group) {
                in = true;
            }
        }
        if (!in) {
            return false;
        }
        if (group == LIMITED_GROUP) {
            int item = (id >>> 8) & 0xFF;
            return item >= LIMITED_FIRST && item <= LIMITED_LAST;
        }
        return true;
    }

    /**
     * The named reading ids of the groups ({@code listed} rows are {name, id, isSensor}, private-looking names already left out),
     * then the unnamed slots of UnnamedScan's rule: items from 0x01 up to the highest named item of the group plus 0x10, that no
     * constant names, function groups and sensor groups each.
     */
    static Plan plan(List<Object[]> listed, UnnamedScan.Named named) {
        Plan plan = new Plan();
        Set<String> seen = new HashSet<>();
        for (Object[] row : listed) {
            int id = (Integer) row[1];
            boolean sensor = (Boolean) row[2];
            if (inScope(id) && seen.add((sensor ? "s" : "f") + id)) {
                plan.targets.add(new Target(id, sensor, (String) row[0]));
                plan.ids.add(id);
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
            TreeMap<Integer, Integer> groups = UnnamedScan.groupsOf(sensor ? named.sensors : named.functions);
            for (int g : GROUPS) {
                if (!groups.containsKey(g)) {
                    continue;
                }
                int last = UnnamedScan.lastItem(groups.get(g));
                for (int item = 1; item <= last; item++) {
                    if (g == LIMITED_GROUP && (item < LIMITED_FIRST || item > LIMITED_LAST)) {
                        continue;
                    }
                    int id = (g << 16) | (item << 8);
                    if (!namedItems.contains(id >>> 8) && seen.add((sensor ? "s" : "f") + id)) {
                        plan.targets.add(new Target(id, sensor, NavSweep.UNNAMED_KEY));
                        plan.ids.add(id);
                    }
                }
            }
        }
        return plan;
    }

    /* ------------------------------------------------------------------ the run */

    /** One value read: a signal and the capture key it goes under. */
    private static final class Task {
        final Target target;
        final VehicleSignals.Signal signal;
        final String key;

        Task(Target target, VehicleSignals.Signal signal) {
            this.target = target;
            this.signal = signal;
            this.key = signal.endpoint();
        }
    }

    /** Counts of one stretch (a 10 s window, or the whole run). Used under {@code stats} only. */
    private static final class Counts {
        int reads;
        int changes;
        int failures;
        int notNumbers;
        int slowReads;
        int jumps;
        int skipped;
        int lateB;
        int lateLock;
        int lateOther;
        int over20;
        int over40;
        int over100;
        long aGapMax;
        long gapMin = -1;
        long gapMax;
        int bReads;
        int bSlow;
        int bThrew;
        /** The gaps between changes in this window, in ms (not merged into the whole run's). */
        final List<Long> gaps = new ArrayList<>();

        void add(Counts o) {
            reads += o.reads;
            changes += o.changes;
            failures += o.failures;
            notNumbers += o.notNumbers;
            slowReads += o.slowReads;
            jumps += o.jumps;
            skipped += o.skipped;
            lateB += o.lateB;
            lateLock += o.lateLock;
            lateOther += o.lateOther;
            over20 += o.over20;
            over40 += o.over40;
            over100 += o.over100;
            aGapMax = Math.max(aGapMax, o.aGapMax);
            if (o.gapMin >= 0 && (gapMin < 0 || o.gapMin < gapMin)) {
                gapMin = o.gapMin;
            }
            gapMax = Math.max(gapMax, o.gapMax);
            bReads += o.bReads;
            bSlow += o.bSlow;
            bThrew += o.bThrew;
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
    private final VehicleSignals.Signal speedSignal = new VehicleSignals.Signal("speed", VehicleSignals.Kind.SENSOR_VALUE, CarSensors.SPEED, 0, "speed");
    private long startedAt;

    /** Written on the scheduler's thread; writeEnd reads these two from the session's thread, so they are volatile. */
    private volatile long baseMono;
    private volatile long windowStart;

    /** Used on the scheduler's thread only. */
    private long slotIdx;
    private boolean started;
    private long prevAStart;
    private boolean prevBOverran;
    private boolean prevAOverran;
    private boolean hasLast;
    private double lastV;
    private long lastWall;
    private long lastMono;
    private long lastChangeMono;
    private long nextSummaryAt;
    private final Map<String, String> last = new HashMap<>();
    private final List<Task> work = new ArrayList<>();
    private final Set<String> taskKeys = new HashSet<>();
    private int cursor;
    private long roundStart;
    private int supportCursor;
    private final List<Target> pendingZones = new ArrayList<>();
    private final Map<String, Long> noteAt = new HashMap<>();
    private final List<String[]> pending = new ArrayList<>();

    /** Shared with the screen and the end line; held for a moment, never while reading or while asking the host. */
    private final Object stats = new Object();
    private boolean closed;
    private boolean ended;
    private Counts win = new Counts();
    private final Counts tot = new Counts();
    private int records;
    private long bytes;
    private int dropped;
    private boolean capped;
    private int rounds;
    private long lastRoundMs;
    private long maxRoundMs;
    private int notes;
    private int notesSuppressed;
    private int summaries;
    private int jumpLines;
    private int jumpsDropped;
    private boolean snapshotDone;
    private double lastKmh = -1;

    SignSpeed(Capture capture, GuidedSession.Clock wall, GuidedSession.Clock mono, String stepId, Source src, Plan plan, String before,
            long limitMs, NavSweep.Scheduler scheduler, NavSweep.Host host) {
        this(capture, wall, mono, stepId, src, plan, before, limitMs, scheduler, host, MAX_RECORDS, MAX_BYTES);
    }

    /** As above with the caps of B given (tests only: the real ones are {@link #MAX_RECORDS} and {@link #MAX_BYTES}). */
    SignSpeed(Capture capture, GuidedSession.Clock wall, GuidedSession.Clock mono, String stepId, Source src, Plan plan, String before,
            long limitMs, NavSweep.Scheduler scheduler, NavSweep.Host host, int maxRecords, long maxBytes) {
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
        this.scheduler = scheduler;
        this.host = host;
        this.startedAt = wall.now();
        for (Target t : plan.targets) {
            if (t.sensor) {
                addTask(t, VehicleSignals.Kind.SENSOR_EVENT, 0);
                addTask(t, VehicleSignals.Kind.SENSOR_VALUE, 0);
            } else {
                addTask(t, VehicleSignals.Kind.FUNCTION, 0);
                addTask(t, VehicleSignals.Kind.CUSTOMIZE, EcarxReader.ZONE_GLOBAL);
            }
        }
    }

    private void addTask(Target t, VehicleSignals.Kind kind, int zone) {
        Task task = new Task(t, new VehicleSignals.Signal(t.name, kind, t.id, zone, t.name));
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
                return "Starting… speed every " + SLOT_MS + " ms and " + plan.idCount() + " ids chosen.";
            }
            return String.format(Locale.US, "Speed %d reads · %d ids · round %d%s · %d records written", win.reads + tot.reads,
                    plan.idCount(), rounds, rounds == 0 ? "" : " (" + lastRoundMs / 1000 + " s)", records);
        }
    }

    /** The before answer and the header, then the first slot, now. Called once, after the step has started. */
    void begin() {
        startedAt = wall.now();
        baseMono = mono.now();
        roundStart = baseMono;
        windowStart = baseMono;
        nextSummaryAt = baseMono + SUMMARY_MS;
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
        scheduler.run(0, new Runnable() {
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
        Json.Arr ids = Json.arr();
        for (Target t : plan.targets) {
            ids.add(t.label());
        }
        Json.Arr groups = Json.arr();
        for (int g : GROUPS) {
            groups.add(VehicleSignals.hex(g << 16).substring(0, 6) + (g == LIMITED_GROUP ? " items 0x30-0x3F" : ""));
        }
        return Json.obj().put("beforeQuestion", GuidedSession.SIGN_BEFORE_QUESTION).put("beforeAnswer", before)
                .put("limitMs", limitMs).put("slotMs", SLOT_MS).put("summaryMs", SUMMARY_MS).put("supportMs", SUPPORT_MS)
                .put("speed", "sensorValue " + VehicleSignals.hex(CarSensors.SPEED) + " in m/s, converted x 3.6 for the jump check")
                .put("jumpKmh", JUMP_KMH).put("groups", groups).put("idCount", plan.idCount()).put("ids", ids)
                .put("scheduler", "one thread, fixed slots: speed first, then at most one sign read if time is left in the slot")
                .put("snapshot", "the first value of each sign read, then changes only; the first round's length is written when it ends")
                .put("maxRecords", maxRecords).put("maxBytes", maxBytes).put("maxJumpLines", MAX_JUMP_LINES).put("maxNotes", MAX_NOTES)
                .put("maxSummaries", MAX_SUMMARIES).toString();
    }

    /* ------------------------------------------------------------------ one slot */

    private void tick() {
        if (over()) {
            close();
            return;
        }
        final long due = baseMono + slotIdx * SLOT_MS;
        long start = mono.now();
        long aGap = started ? start - prevAStart : 0;
        // The cause of a late A read: the part B read before it ran over its slot, or A's own read before it did (the reader was busy)
        String cause = null;
        if (started && aGap > SLOT_MS + LATE_MS) {
            cause = prevBOverran ? "B" : prevAOverran ? "lock" : "other";
        }
        boolean wasStarted = started;
        started = true;
        prevAStart = start;
        readSpeed(start, cause, wasStarted, aGap);
        long afterA = mono.now();
        prevAOverran = afterA > due + SLOT_MS;
        if (over()) {
            close();
            return;
        }
        if (afterA >= nextSummaryAt) {
            summarise(afterA);
        }
        prevBOverran = false;
        if (afterA < due + SLOT_MS) {
            readB(afterA);
            prevBOverran = mono.now() > due + SLOT_MS;
            if (!pending.isEmpty() && !flush()) {
                close();
                return;
            }
        }
        long end = mono.now();
        long nextDue = due + SLOT_MS;
        long extra = end > nextDue ? (end - nextDue + SLOT_MS - 1) / SLOT_MS : 0;
        if (extra > 0) {
            synchronized (stats) {
                win.skipped += (int) extra;
            }
        }
        slotIdx = slotIdx + 1 + extra;
        long delay = Math.max(0, baseMono + slotIdx * SLOT_MS - end);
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

    /** Part A: one speed read, judged and counted; a jump or a trouble that needs a line is written (outside the stats lock). */
    private void readSpeed(long start, String cause, boolean wasStarted, long aGap) {
        EcarxReader.Reading r;
        try {
            r = src.read(speedSignal);
        } catch (Throwable t) {
            r = new EcarxReader.Reading(null, EcarxReader.describe(t), 0);
        }
        long end = mono.now();
        long took = end - start;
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
        boolean jump = false;
        double from = 0;
        long fromAt = 0;
        long fromMono = 0;
        synchronized (stats) {
            win.reads++;
            if (cause != null) {
                if ("B".equals(cause)) {
                    win.lateB++;
                } else if ("lock".equals(cause)) {
                    win.lateLock++;
                } else {
                    win.lateOther++;
                }
            }
            if (wasStarted) {
                win.aGapMax = Math.max(win.aGapMax, aGap);
                if (aGap > SLOT_MS) {
                    win.over20++;
                }
                if (aGap > 2 * SLOT_MS) {
                    win.over40++;
                }
                if (aGap > 5 * SLOT_MS) {
                    win.over100++;
                }
            }
            if (took > SLOT_MS) {
                win.slowReads++;
            }
            if (bad != null) {
                if (r.ok()) {
                    win.notNumbers++;
                } else {
                    win.failures++;
                }
            } else {
                lastKmh = v * KMH_PER_MPS;
                if (hasLast && v != lastV) {
                    win.changes++;
                    long gap = end - lastChangeMono;
                    win.gaps.add(gap);
                    if (win.gapMin < 0 || gap < win.gapMin) {
                        win.gapMin = gap;
                    }
                    win.gapMax = Math.max(win.gapMax, gap);
                    if (Math.abs(v - lastV) * KMH_PER_MPS > JUMP_KMH + JUMP_TOLERANCE_KMH) {
                        win.jumps++;
                        if (jumpLines < MAX_JUMP_LINES) {
                            jumpLines++;
                            jump = true;
                            from = lastV;
                            fromAt = lastWall;
                            fromMono = lastMono;
                        } else {
                            jumpsDropped++;
                        }
                    }
                }
            }
        }
        if (bad == null) {
            if (!hasLast || v != lastV) {
                lastChangeMono = end;
            }
            hasLast = true;
            lastV = v;
            lastWall = at;
            lastMono = end;
        }
        if (jump) {
            final String line = Json.obj().put("fromKmh", String.format(Locale.US, "%.2f", from * KMH_PER_MPS))
                    .put("toKmh", String.format(Locale.US, "%.2f", v * KMH_PER_MPS)).put("fromAt", fromAt).put("toAt", at)
                    .put("gapMs", end - fromMono).toString();
            final long stamp = at;
            host.whileRunning(new Runnable() {
                @Override
                public void run() {
                    capture.read(stamp, JUMP, stepId, stamp - startedAt, null, line);
                }
            });
        }
        if (bad != null) {
            note(r.ok() ? "notNumber" : "failed", bad);
        }
        if (took > SLOT_MS) {
            note("slow", "speed read took " + took + " ms");
        }
        if (cause != null) {
            note("late:" + cause, "speed read came " + aGap + " ms after the one before, cause " + cause);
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

    /** The 10 s summary of part A: written through the host, then the window starts again. */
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

    /** The window's summary, or null past the budget. Call under {@code stats}. Gaps are between changes, never a refresh rate. */
    private String summaryLine(long windowMs) {
        if (summaries >= MAX_SUMMARIES) {
            return null;
        }
        summaries++;
        Counts c = win;
        Json.Obj o = Json.obj().put("windowMs", windowMs).put("reads", c.reads).put("changes", c.changes);
        if (lastKmh >= 0) {
            o.put("lastKmh", String.format(Locale.US, "%.2f", lastKmh));
        }
        if (!c.gaps.isEmpty()) {
            long[] g = new long[c.gaps.size()];
            for (int i = 0; i < g.length; i++) {
                g[i] = c.gaps.get(i);
                for (int j = i; j > 0 && g[j - 1] > g[j]; j--) {
                    long t = g[j];
                    g[j] = g[j - 1];
                    g[j - 1] = t;
                }
            }
            o.put("gapMinMs", g[0]).put("gapMedianMs", g[g.length / 2]).put("gapMaxMs", g[g.length - 1]);
        }
        o.put("jumps", c.jumps).put("failures", c.failures).put("notNumbers", c.notNumbers).put("slowReads", c.slowReads)
                .put("aGapMaxMs", c.aGapMax).put("aGapsOver20Ms", c.over20).put("aGapsOver40Ms", c.over40).put("aGapsOver100Ms", c.over100)
                .put("lateStartB", c.lateB).put("lateStartLock", c.lateLock).put("lateStartOther", c.lateOther)
                .put("skippedSlots", c.skipped).put("bReads", c.bReads).put("bSlowReads", c.bSlow).put("bThrew", c.bThrew)
                .put("bRounds", rounds).put("bLastRoundMs", lastRoundMs).put("bRecords", records).put("bDropped", dropped);
        return o.toString();
    }

    /* ------------------------------------------------------------------ part B */

    /** At most one read: a zone list that is due, else a support question that is due, else the next value in the round. */
    private void readB(long now) {
        if (!pendingZones.isEmpty()) {
            Target t = pendingZones.remove(0);
            askZones(t);
            return;
        }
        int n = plan.targets.size();
        for (int k = 0; k < n; k++) {
            Target t = plan.targets.get((supportCursor + k) % n);
            if (t.nextSupportAt <= now) {
                supportCursor = (supportCursor + k + 1) % n;
                askSupport(t, now);
                return;
            }
        }
        if (work.isEmpty()) {
            return;
        }
        Task task = work.get(cursor);
        long t0 = mono.now();
        EcarxReader.Reading r;
        try {
            r = src.read(task.signal);
        } catch (Throwable t) {
            r = new EcarxReader.Reading(null, EcarxReader.describe(t), 0);
            threw(task.key, r.text());
        }
        slowCheck(task.key, mono.now() - t0);
        synchronized (stats) {
            win.bReads++;
        }
        keep(task.key, NavSweep.clean(task.target.unnamed(), r.text()));
        cursor++;
        if (cursor >= work.size()) {
            cursor = 0;
            roundEnded(mono.now());
        }
    }

    private void askSupport(Target t, long now) {
        long t0 = mono.now();
        EcarxReader.Reading r;
        String key = "ecarx:" + (t.sensor ? "sensorSupported:" : "functionSupported:") + VehicleSignals.hex(t.id);
        try {
            r = src.supported(t.sensor, t.id);
        } catch (Throwable e) {
            r = new EcarxReader.Reading(null, EcarxReader.describe(e), 0);
            threw(key, r.text());
        }
        slowCheck(key, mono.now() - t0);
        synchronized (stats) {
            win.bReads++;
        }
        t.nextSupportAt = now + SUPPORT_MS;
        keep(key, NavSweep.clean(false, r.text()));
        boolean says = EcarxReader.saysSupported(r);
        // O7: a function that starts to say yes (at the start, or mid-drive) has its zones asked again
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
        } catch (Throwable e) {
            zones = null;
            text = "!" + EcarxReader.describe(e);
            threw(key, text);
        }
        slowCheck(key, mono.now() - t0);
        synchronized (stats) {
            win.bReads++;
        }
        keep(key, text);
        if (zones != null) {
            for (int z : zones) {
                addTask(t, VehicleSignals.Kind.FUNCTION_ZONE, z);
            }
        }
    }

    private void threw(String key, String text) {
        synchronized (stats) {
            win.bThrew++;
        }
        note("threw:" + key, "read threw: " + text);
    }

    private void slowCheck(String key, long took) {
        if (took > SLOT_MS) {
            synchronized (stats) {
                win.bSlow++;
            }
            note("slow:" + key, "read took " + took + " ms");
        }
    }

    /** The first value of a key, or a changed one, waits for the end of the slot to be written. */
    private void keep(String key, String value) {
        boolean seen = last.containsKey(key);
        String prev = last.get(key);
        if (seen && prev.equals(value)) {
            return;
        }
        last.put(key, value);
        pending.add(new String[] {key, prev, value});
    }

    /** The end of one round of values: its real length is kept, and written once for the first round (the snapshot). */
    private void roundEnded(long now) {
        long len = now - roundStart;
        roundStart = now;
        boolean first;
        synchronized (stats) {
            rounds++;
            lastRoundMs = len;
            maxRoundMs = Math.max(maxRoundMs, len);
            first = !snapshotDone;
            snapshotDone = true;
        }
        if (first) {
            final String line = Json.obj().put("roundMs", len).put("values", work.size()).put("ids", plan.idCount()).toString();
            host.whileRunning(new Runnable() {
                @Override
                public void run() {
                    long at = wall.now();
                    capture.read(at, SNAPSHOT, stepId, at - startedAt, null, line);
                }
            });
        }
    }

    /** Writes this slot's values; false if the step is over. Past a cap nothing more is written (counted, one line says so). */
    private boolean flush() {
        final List<String[]> out = new ArrayList<>(pending);
        pending.clear();
        return host.whileRunning(new Runnable() {
            @Override
            public void run() {
                long at = wall.now();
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
                                .put("text", "sign values stop here; speed summaries go on").toString());
                    }
                }
            }
        });
    }

    /**
     * The last window's summary and the end line: totals, B's real round length, what was dropped. Once; the session calls it just
     * before the end marker, under its lock, so these are written directly.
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
            windowLine = win.reads > 0 ? summaryLine(now - windowStart) : null;
            tot.add(win);
            win = new Counts();
            Counts c = tot;
            text = Json.obj().put("reads", c.reads).put("changes", c.changes).put("failures", c.failures).put("notNumbers", c.notNumbers)
                    .put("slowReads", c.slowReads).put("jumps", c.jumps).put("jumpsDropped", jumpsDropped).put("skippedSlots", c.skipped)
                    .put("aGapMaxMs", c.aGapMax).put("aGapsOver20Ms", c.over20).put("aGapsOver40Ms", c.over40)
                    .put("aGapsOver100Ms", c.over100).put("lateStartB", c.lateB).put("lateStartLock", c.lateLock)
                    .put("lateStartOther", c.lateOther).put("gapMinMs", c.gapMin).put("gapMaxMs", c.gapMax).put("bReads", c.bReads)
                    .put("bSlowReads", c.bSlow).put("bThrew", c.bThrew).put("bRounds", rounds).put("bLastRoundMs", lastRoundMs)
                    .put("bMaxRoundMs", maxRoundMs).put("records", records).put("bytes", bytes).put("dropped", dropped)
                    .put("capped", capped).put("notes", notes).put("notesSuppressed", notesSuppressed)
                    .put("elapsedMs", now - baseMono).toString();
        }
        long at = wall.now();
        if (windowLine != null) {
            capture.read(at, SUMMARY, stepId, at - startedAt, null, windowLine);
        }
        capture.read(at, END, stepId, at - startedAt, null, text);
    }
}
