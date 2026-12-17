package com.zkerhub.link.readings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * The Navigation sweep step (N-PROBE-1, N-PROBE-2, N-PROBE-5, N-PROBE-6): started parked in P, it reads every readable source
 * in a pass: every named reading that could be read, every unnamed ID next to the named ones, and the Settings tables. The
 * first pass is the start pass (the "1 No route" baseline); another follows 10 seconds after the one before ends (every 3 seconds for a
 * while after "Guidance was on"), also while another app is in front (the step runs under BackgroundWatch). The capture gets the first full snapshot once, then every key that changed since
 * the pass before, each with its time, minus the keys that changed by themselves in the first three passes. "Guidance was on"
 * and "Route ended" are optional time stamps the owner taps on return; they also change when the next pass starts (N-PROBE-11).
 *
 * <p>Reads only. The car and Settings are reached through {@link Source}, which has a value read, the gear and the Settings
 * map, nothing else; ECARX reads go through {@link EcarxReader} and the reflection gate as always, and Settings through
 * {@code NavSettings}, the one file that names a content resolver. The sweep ends when the gear reads as not P twice in a row.</p>
 */
final class NavSweep {
    /** The start pass's label (the baseline, written by the sweep itself). */
    static final String START_LABEL = "1 No route";
    /** The owner's optional labels: a time stamp each, once, in any order. */
    static final List<String> MARKS = Collections.unmodifiableList(Arrays.asList("Guidance was on", "Route ended"));
    static final String MARK_HEADING = "Time stamps (optional, tap when you are back here)";
    /** A pass starts this long after the one before it ends. */
    static final long PERIOD_MS = 10_000;
    /** After "Guidance was on" a pass starts this long after the one before it ends, for {@link #FAST_WINDOW_MS} (N-PROBE-11). */
    static final long FAST_PERIOD_MS = 3_000;
    static final long FAST_WINDOW_MS = 90_000;
    /** Volatile-key changes written inside a mark window: per pass and per run; the rest are counted. */
    static final int MAX_VOLATILE_CHANGES = 400;
    static final int MAX_RUN_VOLATILE_CHANGES = 2000;
    /** Keys that change between the first this-many passes change by themselves and are dropped. */
    static final int VOLATILE_PASSES = 3;
    /** The gear must read as not P this many times in a row (readable reads only) before the sweep ends. */
    static final int LEAVE_READS = 2;
    /** A failed gear read at the start is tried again after this long. */
    static final long GEAR_RETRY_MS = 2_000;
    /** One pass stops reading after this long. */
    static final long PASS_BUDGET_MS = 20_000;
    /** A pass keeps at most this many keys. */
    static final int MAX_KEYS = 12_000;
    /** Keys per capture line. */
    static final int SNAPSHOT_CHUNK = 100;
    static final int CHANGE_CHUNK = 50;
    /** Changed keys written per mark and volatile keys listed; the rest are counted. */
    static final int MAX_CHANGES = 400;
    /** Changed keys written in the whole run; the rest are counted (the sweep bypasses the session's line cap). */
    static final int MAX_RUN_CHANGES = 4000;
    static final int MAX_VOLATILE = 2000;
    static final int MAX_VALUE_CHARS = 120;
    /** A Settings value longer than this, or holding an @, is recorded by its length only. */
    static final int MAX_SETTING_CHARS = 64;
    /** The gate is asked at least this often while reading ids. */
    static final int GATE_EVERY = 100;
    /** The gear sensor's value for P (VehicleSignals.describe). */
    static final String PARK = "2097712";
    /** Name given to the IDs no constant names. */
    static final String UNNAMED_KEY = "unnamed";

    static final String MARK = "probe:navMark";
    static final String SNAPSHOT = "probe:navSnapshot";
    static final String PASS = "probe:navPass";
    static final String VOLATILE = "probe:navVolatile";
    static final String CHANGES = "probe:navChanges";
    /** Changes of keys that were volatile at rest, written apart while a mark window is open (N-PROBE-11). */
    static final String VOLATILE_CHANGES = "probe:navVolatileChanges";
    static final String DROPPED = "probe:navDropped";

    /** What a pass may ask of the car and of Settings. */
    interface Source {
        EcarxReader.Reading read(VehicleSignals.Signal s);

        EcarxReader.Reading gear();

        /** Settings.Global, System and Secure as {@code settings:<table>:<name>} keys; any trouble goes in {@code notes}. */
        Map<String, String> settings(List<String> notes);
    }

    /** Asked between chunks of reads: false once the step is closed or the gear is no longer P. */
    interface Gate {
        boolean open();
    }

    static final Gate ALWAYS_OPEN = new Gate() {
        @Override
        public boolean open() {
            return true;
        }
    };

    /** The running step as the sweep sees it. */
    interface Host {
        /** True once the step is over or past its time limit (asking may end the step itself). */
        boolean over();

        /** Runs {@code body} only while the step runs, holding the step's lock: nothing can follow the step's end marker. */
        boolean whileRunning(Runnable body);

        /** Ends the step for {@code reason} (not in P, left P). */
        void end(String reason);
    }

    /** Runs a task later on one thread; {@code stop} ends it. */
    interface Scheduler {
        void run(long delayMs, Runnable task);

        void stop();
    }

    /** One pass: what was read, and how it ended. */
    static final class Snap {
        final TreeMap<String, String> values = new TreeMap<>();
        boolean complete = true;
        /** The gate closed mid-pass (step ended or left P): the pass is thrown away, never a mark. */
        boolean aborted;
        String stoppedBy;
        int ecarx;
        int settings;
        int controlsRead;
        int controlsWithValue;
        String controls = "";
        long ms;
        final List<String> notes = new ArrayList<>();
    }

    static Scheduler daemonScheduler() {
        final ScheduledExecutorService ex = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "probe-nav");
                t.setDaemon(true);
                return t;
            }
        });
        return new Scheduler() {
            @Override
            public void run(long delayMs, Runnable task) {
                try {
                    ex.schedule(task, delayMs, TimeUnit.MILLISECONDS);
                } catch (RuntimeException stopped) {
                    // the step ended: nothing more is read
                }
            }

            @Override
            public void stop() {
                ex.shutdownNow();
            }
        };
    }

    /* ------------------------------------------------------------------ pure parts */

    /** {@code ecarx:fn:0xID[:zone]} for function reads, {@code ecarx:sensor:0xID} for sensor events, {@code :v} for sensor values. */
    static String keyOf(VehicleSignals.Signal s) {
        String id = VehicleSignals.hex(s.id);
        if (s.kind == VehicleSignals.Kind.FUNCTION) {
            return "ecarx:fn:" + id;
        }
        if (s.kind == VehicleSignals.Kind.FUNCTION_ZONE) {
            return "ecarx:fn:" + id + ":" + VehicleSignals.hex(s.zone);
        }
        if (s.kind == VehicleSignals.Kind.CUSTOMIZE) {
            return "ecarx:fn:" + id + ":" + VehicleSignals.hex(s.zone) + ":f";
        }
        return "ecarx:sensor:" + id + (s.kind == VehicleSignals.Kind.SENSOR_EVENT ? "" : ":v");
    }

    static boolean inPark(EcarxReader.Reading gear) {
        return gear != null && gear.ok() && PARK.equals(gear.value);
    }

    /**
     * What a pass reads: the support check's readable list (private-looking names left out, one read per key), then every
     * unnamed item slot of every group the named IDs live in, the way the unnamed scan enumerates them but read by value.
     */
    static List<VehicleSignals.Signal> plan(List<VehicleSignals.Signal> readable, UnnamedScan.Named named) {
        List<VehicleSignals.Signal> out = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        for (VehicleSignals.Signal s : readable) {
            if (Probes.isPrivateConstant(s.key.substring(s.key.indexOf('.') + 1))) {
                continue;
            }
            if (keys.add(keyOf(s))) {
                out.add(s);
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
        for (Map.Entry<Integer, Integer> g : UnnamedScan.groupsOf(named.functions).entrySet()) {
            for (int item = 1; item <= UnnamedScan.lastItem(g.getValue()); item++) {
                int id = (g.getKey() << 16) | (item << 8);
                if (!namedItems.contains(id >>> 8)) {
                    out.add(new VehicleSignals.Signal(UNNAMED_KEY, VehicleSignals.Kind.FUNCTION, id, 0, UNNAMED_KEY));
                }
            }
        }
        for (Map.Entry<Integer, Integer> g : UnnamedScan.groupsOf(named.sensors).entrySet()) {
            for (int item = 1; item <= UnnamedScan.lastItem(g.getValue()); item++) {
                int id = (g.getKey() << 16) | (item << 8);
                if (!namedItems.contains(id >>> 8)) {
                    out.add(new VehicleSignals.Signal(UNNAMED_KEY, VehicleSignals.Kind.SENSOR_EVENT, id, 0, UNNAMED_KEY));
                    out.add(new VehicleSignals.Signal(UNNAMED_KEY, VehicleSignals.Kind.SENSOR_VALUE, id, 0, UNNAMED_KEY));
                }
            }
        }
        return out;
    }

    /** The eight IDs in modules nothing uses, read like the others: a car that gives them values answers anything. */
    static List<VehicleSignals.Signal> controls(UnnamedScan.Named named) {
        List<VehicleSignals.Signal> out = new ArrayList<>();
        List<Integer> ids = UnnamedScan.controlIds(named);
        for (int i = 0; i < ids.size(); i++) {
            out.add(new VehicleSignals.Signal(UNNAMED_KEY, i % 2 == 0 ? VehicleSignals.Kind.FUNCTION : VehicleSignals.Kind.SENSOR_EVENT,
                    ids.get(i), 0, UNNAMED_KEY));
        }
        return out;
    }

    private static final Pattern PLAIN = Pattern.compile("-?\\d+(\\.\\d+)?|true|false|null|![\\s\\S]*");

    /**
     * A value as it goes in the capture: arrays by name only, an unnamed ID's text by length only (it could be an identifier),
     * anything else clipped.
     */
    static String clean(boolean unnamed, String text) {
        if (text == null) {
            return "null";
        }
        if (text.startsWith("[") && text.matches("\\[[A-Za-z]@[0-9a-f]+")) {
            return "bytes";
        }
        if (unnamed && !PLAIN.matcher(text).matches()) {
            return "text skipped (" + text.length() + ")";
        }
        return text.length() > MAX_VALUE_CHARS ? text.substring(0, MAX_VALUE_CHARS) + "…" : text;
    }

    /** A Settings value as it goes in the capture: long ones and anything with an @ (an address) by length only. */
    static String cleanSetting(String text) {
        if (text != null && (text.length() > MAX_SETTING_CHARS || text.indexOf('@') >= 0)) {
            return "<" + text.length() + " chars>";
        }
        return clean(false, text);
    }

    /** One pass over Settings, then the plan, then the controls; the budget and the key cap end it early and say so. */
    static Snap take(Source src, List<VehicleSignals.Signal> plan, List<VehicleSignals.Signal> controls, GuidedSession.Clock clock,
            long budgetMs) {
        return take(src, plan, controls, clock, budgetMs, ALWAYS_OPEN);
    }

    /** As above; the gate is asked before Settings, after it, every {@link #GATE_EVERY} ids, before the controls and at the end. */
    static Snap take(Source src, List<VehicleSignals.Signal> plan, List<VehicleSignals.Signal> controls, GuidedSession.Clock clock,
            long budgetMs, Gate gate) {
        Snap snap = new Snap();
        long start = clock.now();
        long deadline = start + budgetMs;
        if (!gate.open()) {
            return abort(snap, clock, start);
        }
        for (Map.Entry<String, String> e : src.settings(snap.notes).entrySet()) {
            if (snap.values.size() >= MAX_KEYS) {
                snap.complete = false;
                snap.stoppedBy = "keys";
                break;
            }
            snap.values.put(e.getKey(), cleanSetting(e.getValue()));
            snap.settings++;
        }
        if (!gate.open()) {
            return abort(snap, clock, start);
        }
        for (VehicleSignals.Signal s : plan) {
            if (snap.stoppedBy != null) {
                break;
            }
            if (clock.now() > deadline) {
                snap.complete = false;
                snap.stoppedBy = "time";
                break;
            }
            if (snap.values.size() >= MAX_KEYS) {
                snap.complete = false;
                snap.stoppedBy = "keys";
                break;
            }
            if (snap.ecarx % GATE_EVERY == 0 && snap.ecarx > 0 && !gate.open()) {
                return abort(snap, clock, start);
            }
            EcarxReader.Reading r = src.read(s);
            snap.values.put(keyOf(s), clean(UNNAMED_KEY.equals(s.key), r.text()));
            snap.ecarx++;
        }
        if (!gate.open()) {
            return abort(snap, clock, start);
        }
        StringBuilder cs = new StringBuilder();
        for (VehicleSignals.Signal s : controls) {
            EcarxReader.Reading r = src.read(s);
            snap.controlsRead++;
            snap.controlsWithValue += Probes.needsFloat(r) ? 0 : 1;
            cs.append(cs.length() == 0 ? "" : ",").append(VehicleSignals.hex(s.id)).append('=').append(clean(true, r.text()));
        }
        snap.controls = cs.toString();
        if (!gate.open()) {
            return abort(snap, clock, start);
        }
        snap.ms = clock.now() - start;
        return snap;
    }

    private static Snap abort(Snap snap, GuidedSession.Clock clock, long start) {
        snap.aborted = true;
        snap.complete = false;
        snap.stoppedBy = "left";
        snap.ms = clock.now() - start;
        return snap;
    }

    /**
     * Keys whose value differs, as {before, after} (null for absent). A pass that stopped early did not read everything:
     * a key it lacks is unknown, not gone, and a key only it has is not new.
     */
    static TreeMap<String, String[]> diff(Snap before, Snap after) {
        TreeMap<String, String[]> out = new TreeMap<>();
        for (Map.Entry<String, String> e : before.values.entrySet()) {
            String now = after.values.get(e.getKey());
            if (now == null ? after.complete : !now.equals(e.getValue())) {
                out.put(e.getKey(), new String[] {e.getValue(), now});
            }
        }
        for (Map.Entry<String, String> e : after.values.entrySet()) {
            if (!before.values.containsKey(e.getKey()) && before.complete) {
                out.put(e.getKey(), new String[] {null, e.getValue()});
            }
        }
        return out;
    }

    /** The changes whose key is in {@code keys}. */
    static TreeMap<String, String[]> onlyKeys(TreeMap<String, String[]> changes, Set<String> keys) {
        TreeMap<String, String[]> out = new TreeMap<>();
        for (Map.Entry<String, String[]> e : changes.entrySet()) {
            if (keys.contains(e.getKey())) {
                out.put(e.getKey(), e.getValue());
            }
        }
        return out;
    }

    static TreeMap<String, String[]> dropKeys(TreeMap<String, String[]> changes, Set<String> keys) {
        TreeMap<String, String[]> out = new TreeMap<>();
        for (Map.Entry<String, String[]> e : changes.entrySet()) {
            if (!keys.contains(e.getKey())) {
                out.put(e.getKey(), e.getValue());
            }
        }
        return out;
    }

    /* ------------------------------------------------------------------ the passes */

    private final Capture capture;
    private final GuidedSession.Clock clock;
    private final String stepId;
    private final Source src;
    private final List<VehicleSignals.Signal> plan;
    private final List<VehicleSignals.Signal> controls;
    private final Scheduler scheduler;
    private final Runnable changed;
    private final Host host;
    private long startedAt;
    /** A pass is reading now: the next one is scheduled only when it ends, so there is never more than one. */
    private boolean busy;
    private boolean closed;
    private boolean leftP;
    /** Gear reads in a row that were readable and not P. */
    private int notParked;
    /** Gear reads in a row at the start that failed. */
    private int gearFails;
    private int passes;
    private int runChanges;
    private int runVolatileChanges;
    /** The newest request wins: a task scheduled earlier than the latest one does nothing. */
    private int ticket;
    /** Passes start every {@link #FAST_PERIOD_MS} until this time (0: not after a "Guidance was on" tap). */
    private long fastUntil;
    /** Changes of volatile keys are written apart up to this time (a tap opens the window). */
    private long windowUntil;
    /** A "Route ended" tap asked for a pass at once; the next pass to start clears it. */
    private boolean routePassWanted;
    /** The newest value of every key seen so far; each pass is compared with it. */
    private Snap state;
    private final Set<String> volatileKeys = new TreeSet<>();
    private final List<String> labelled = new ArrayList<>();
    private final List<Object[]> pending = new ArrayList<>();
    private String message = "";
    /** Asked between chunks of a pass: the step is still running within its limit, and the gear has not read as not P twice in a row. */
    private final Gate gate = new Gate() {
        @Override
        public boolean open() {
            if (host.over()) {
                return false;
            }
            synchronized (NavSweep.this) {
                if (closed) {
                    return false;
                }
            }
            EcarxReader.Reading g = src.gear();
            synchronized (NavSweep.this) {
                if (g != null && g.ok()) {
                    notParked = PARK.equals(g.value) ? 0 : notParked + 1;
                }
                if (notParked >= LEAVE_READS) {
                    leftP = true;
                    return false;
                }
                return !closed;
            }
        }
    };

    NavSweep(Capture capture, GuidedSession.Clock clock, String stepId, Source src, List<VehicleSignals.Signal> plan,
            List<VehicleSignals.Signal> controls, Scheduler scheduler, Runnable changed, Host host) {
        this.capture = capture;
        this.clock = clock;
        this.stepId = stepId;
        this.src = src;
        this.plan = plan;
        this.controls = controls;
        this.scheduler = scheduler;
        this.changed = changed;
        this.host = host;
        this.startedAt = clock.now();
    }

    synchronized int passes() {
        return passes;
    }

    synchronized String message() {
        return message;
    }

    /** The first pass, now; every later one after the wait {@link #nextDelay} gives. Called once, after the step has started. */
    void begin() {
        synchronized (this) {
            startedAt = clock.now();
            message = "Reading… (the start pass, up to " + PASS_BUDGET_MS / 1000 + " s)";
        }
        schedulePass(0);
        changed.run();
    }

    /** The step ended: nothing more is read or written. */
    void close() {
        synchronized (this) {
            closed = true;
        }
        scheduler.stop();
    }

    private void schedulePass(long delayMs) {
        final int mine;
        synchronized (this) {
            mine = ++ticket;
        }
        scheduler.run(delayMs, new Runnable() {
            @Override
            public void run() {
                synchronized (NavSweep.this) {
                    if (mine != ticket) {
                        return;   // a later request replaced this one
                    }
                }
                try {
                    passNow();
                } catch (Throwable t) {
                    synchronized (NavSweep.this) {
                        busy = false;
                        message = "A read failed: " + EcarxReader.describe(t);
                        if (!closed) {
                            long at = clock.now();
                            capture.read(at, PASS + ":" + (passes + 1), stepId, at - startedAt, null, "failed: " + EcarxReader.describe(t));
                        }
                    }
                    changed.run();
                    schedulePass(nextDelay());
                }
            }
        });
    }

    /** The wait before the next pass: at once after a "Route ended" tap, short inside the window after "Guidance was on", else the period. */
    private synchronized long nextDelay() {
        if (routePassWanted) {
            return 0;
        }
        return clock.now() < fastUntil ? FAST_PERIOD_MS : PERIOD_MS;
    }

    /**
     * A tap on a label: a time stamp that also changes when the next pass starts (N-PROBE-11). Each label once, in any order, after the start pass. A tap while a pass
     * is reading is queued and written right after it, stamped with the moment of the tap. Returns the line for the screen.
     */
    String tap(final String label) {
        if (!MARKS.contains(label)) {
            return "Not recorded: not a label.";
        }
        final long at = clock.now();
        synchronized (this) {
            if (closed) {
                return "Not recorded: the step has ended.";
            }
            if (passes == 0 && !busy) {
                return "Not recorded: wait for the start pass.";
            }
            if (labelled.contains(label)) {
                return "Not recorded: " + label + " is already recorded.";
            }
            labelled.add(label);
            openWindow(label, at);
            if (busy) {
                pending.add(new Object[] {label, at});
                return "Queued: " + label + " (written when the read ends)";
            }
        }
        final boolean[] wrote = {false};
        host.whileRunning(new Runnable() {
            @Override
            public void run() {
                wrote[0] = !isClosed();
                if (wrote[0]) {
                    writeLabel(label, at);
                }
            }
        });
        if (!wrote[0]) {
            synchronized (this) {
                labelled.remove(label);
            }
            return "Not recorded: the step has ended.";
        }
        // No pass is reading: the pass already queued gives way to the one this label asks for
        schedulePass(nextDelay());
        return "Recorded: " + label + " at " + mmss(at - startedAt);
    }

    /** What a label does to the rhythm (N-PROBE-11). Under the lock. */
    private void openWindow(String label, long at) {
        if (MARKS.get(0).equals(label)) {
            fastUntil = at + FAST_WINDOW_MS;
            windowUntil = Math.max(windowUntil, fastUntil);
        } else {
            fastUntil = 0;
            routePassWanted = true;
            windowUntil = Math.max(windowUntil, at + PERIOD_MS + PASS_BUDGET_MS);
        }
    }

    private synchronized boolean isClosed() {
        return closed;
    }

    private void writeLabel(String label, long at) {
        capture.read(at, MARK, stepId, at - startedAt, null, label);
    }

    private static String mmss(long ms) {
        return String.format(Locale.US, "%d:%02d", ms / 60_000, ms / 1000 % 60);
    }

    private void passNow() {
        final int n;
        synchronized (this) {
            if (closed || busy) {
                return;
            }
            busy = true;
            routePassWanted = false;
            n = passes + 1;
        }
        if (n == 1) {
            EcarxReader.Reading g = src.gear();
            if ((g == null || !g.ok()) && ++gearFails < LEAVE_READS) {
                // O3: a failed read is not a gear that is not P; read it again before refusing
                synchronized (this) {
                    busy = false;
                    message = "Could not read the gear yet, trying again.";
                }
                changed.run();
                schedulePass(GEAR_RETRY_MS);
                return;
            }
            if (!inPark(g)) {
                stopWith("Not started: the car is not in P. Put it in P and tap Start watching again.", "not in P");
                return;
            }
        }
        final Snap snap = take(src, plan, controls, clock, PASS_BUDGET_MS, gate);
        if (snap.aborted) {
            boolean left;
            synchronized (this) {
                left = leftP;
            }
            if (left) {
                stopWith("Ended: the car left P.", "left P");
            } else {
                synchronized (this) {
                    busy = false;
                }
            }
            return;
        }
        boolean wrote = host.whileRunning(new Runnable() {
            @Override
            public void run() {
                record(n, snap);
            }
        });
        if (!wrote) {
            return;
        }
        changed.run();
        schedulePass(nextDelay());
    }

    private void stopWith(String text, String reason) {
        synchronized (this) {
            busy = false;
            if (closed) {
                return;
            }
            message = text;
        }
        changed.run();
        host.end(reason);
    }

    /** Writes what one finished pass found, then the labels tapped while it read. Runs while the step runs (never after its end). */
    private void record(int n, Snap snap) {
        synchronized (this) {
            if (closed) {
                return;
            }
            long at = clock.now();
            long since = at - startedAt;
            int count = 0;
            if (n == 1) {
                capture.read(at, MARK, stepId, since, null, START_LABEL);
                chunks(SNAPSHOT, snap.values, SNAPSHOT_CHUNK, at, since);
                state = snap;
            } else {
                TreeMap<String, String[]> found = diff(state, snap);
                if (n <= VOLATILE_PASSES) {
                    for (String key : found.keySet()) {
                        volatileKeys.add(key);
                    }
                } else {
                    TreeMap<String, String[]> kept = dropKeys(found, volatileKeys);
                    count = kept.size();
                    writeChanges(n, kept, at, since, false);
                    if (at <= windowUntil) {
                        writeChanges(n, onlyKeys(found, volatileKeys), at, since, true);
                    }
                }
                // The newest value of every key: what this pass read, and what it did not reach (a complete pass drops what is gone)
                Snap next = new Snap();
                next.complete = state.complete;
                for (Map.Entry<String, String> e : state.values.entrySet()) {
                    String[] change = found.get(e.getKey());
                    if (change == null || change[1] != null) {
                        next.values.put(e.getKey(), e.getValue());
                    }
                }
                for (Map.Entry<String, String> e : snap.values.entrySet()) {
                    next.values.put(e.getKey(), e.getValue());
                }
                state = next;
            }
            capture.read(at, PASS + ":" + n, stepId, since, null, passText(snap));
            if (n == VOLATILE_PASSES) {
                writeVolatile(at, since);
            }
            passes = n;
            message = "Read " + n + " at " + mmss(since) + ": " + snap.values.size() + " values"
                    + (n == 1 ? " (start pass)" : ", " + count + " changed") + (snap.complete ? "" : ", stopped by " + snap.stoppedBy) + ".";
            for (Object[] p : pending) {
                writeLabel((String) p[0], (Long) p[1]);
                message += " " + p[0] + " recorded at " + mmss((Long) p[1] - startedAt) + ".";
            }
            pending.clear();
            busy = false;
        }
    }

    /** The keys that changed between the first three passes: they change by themselves, so they prove nothing. */
    private void writeVolatile(long at, long since) {
        List<String> keys = new ArrayList<>(volatileKeys);
        for (int i = 0; i * 200 < Math.min(keys.size(), MAX_VOLATILE) || i == 0; i++) {
            List<String> part = keys.subList(Math.min(i * 200, keys.size()), Math.min(Math.min((i + 1) * 200, keys.size()), MAX_VOLATILE));
            capture.read(at, VOLATILE + ":" + i, stepId, since, null, Json.arrOf(part.toArray()).toString());
        }
        if (keys.size() > MAX_VOLATILE) {
            capture.read(at, DROPPED, stepId, since, null, "volatile " + (keys.size() - MAX_VOLATILE));
        }
    }

    /** One pass's changed keys, each line stamped with that pass's time; at most {@link #MAX_CHANGES} a pass and {@link #MAX_RUN_CHANGES} a run. */
    private void writeChanges(int pass, TreeMap<String, String[]> kept, long at, long since, boolean apart) {
        String endpoint = apart ? VOLATILE_CHANGES : CHANGES;
        int perPass = apart ? MAX_VOLATILE_CHANGES : MAX_CHANGES;
        int runCap = apart ? MAX_RUN_VOLATILE_CHANGES : MAX_RUN_CHANGES;
        TreeMap<String, String> before = new TreeMap<>();
        TreeMap<String, String> after = new TreeMap<>();
        int n = 0;
        int dropped = 0;
        for (Map.Entry<String, String[]> e : kept.entrySet()) {
            if (n >= perPass || (apart ? runVolatileChanges : runChanges) >= runCap) {
                dropped++;
                continue;
            }
            before.put(e.getKey(), e.getValue()[0] == null ? "-" : e.getValue()[0]);
            after.put(e.getKey(), e.getValue()[1] == null ? "-" : e.getValue()[1]);
            n++;
            if (apart) {
                runVolatileChanges++;
            } else {
                runChanges++;
            }
            if (before.size() == CHANGE_CHUNK) {
                capture.read(at, endpoint + ":" + pass, stepId, since, jsonOf(before), jsonOf(after));
                before.clear();
                after.clear();
            }
        }
        if (!before.isEmpty()) {
            capture.read(at, endpoint + ":" + pass, stepId, since, jsonOf(before), jsonOf(after));
        }
        if (dropped > 0) {
            capture.read(at, DROPPED, stepId, since, null, (apart ? "volatile changes " : "changes ") + dropped + ((apart ? runVolatileChanges : runChanges) >= runCap ? " (run cap)" : ""));
        }
    }

    private void chunks(String endpoint, TreeMap<String, String> values, int size, long at, long since) {
        Json.Obj o = Json.obj();
        for (Map.Entry<String, String> e : values.entrySet()) {
            o.put(e.getKey(), e.getValue());
            if (o.size() == size) {
                capture.read(at, endpoint, stepId, since, null, o.toString());
                o = Json.obj();
            }
        }
        if (o.size() > 0) {
            capture.read(at, endpoint, stepId, since, null, o.toString());
        }
    }

    private static String jsonOf(Map<String, String> m) {
        Json.Obj o = Json.obj();
        for (Map.Entry<String, String> e : m.entrySet()) {
            o.put(e.getKey(), e.getValue());
        }
        return o.toString();
    }

    private static String passText(Snap s) {
        return "keys=" + s.values.size() + " ecarx=" + s.ecarx + " settings=" + s.settings + " ms=" + s.ms + " stoppedBy="
                + (s.stoppedBy == null ? "-" : s.stoppedBy) + " controls=" + s.controlsWithValue + "/" + s.controlsRead + " "
                + s.controls + (s.notes.isEmpty() ? "" : " notes=" + s.notes);
    }
}
