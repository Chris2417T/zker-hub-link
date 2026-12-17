package com.zkerhub.link.readings;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The raw-capture drive step (probe-read-audit spec designer-03, DECISIONS PA1-PA4): everything the car sends, in raw form. One
 * scheduler thread, the car's own apps first (work {@link #WORK_MS}, rest {@link #REST_MS}: 60 % at most, 30 % after a back-off), does
 * three things: a discovery pass over every named id (zones, supported values, bytes, arrays, groups), a fast list read every second
 * (speed, gear, the sign ids, the navigation ids, the charge ids), and bulk rounds of every getter. The read-only listeners of
 * {@link RawListen} push their callbacks into a queue the same thread drains. Every value is written in {@link RawForm}; a change is a
 * different raw text; every dropped record is counted, in a fixed order, inside a byte budget per part and one for the step.
 * Reads and listens only, through {@link Source} and {@link RawListen}; nothing here can change the car. Lines are {@code read} lines
 * ({@code probe:raw...}) so {@link Capture} and the phone see no new type.
 */
final class RawCapture {
    static final String STEP_ID = "rawCapture";
    static final int FORMAT = 1;

    static final long WORK_MS = 120;
    static final long REST_MS = 80;
    static final long BACKOFF_REST_MS = 280;
    static final long FAST_MS = 1000;
    static final int FAST_IDS_PER_SLOT = 300;
    static final long LATE_MS = 50;
    static final long SLOW_MS = 50;
    static final long SUPPORT_MS = 60_000;
    static final long SUMMARY_MS = 10_000;
    static final long MINUTE_MS = 60_000;
    static final long NOTE_MS = 60_000;
    static final long BACKOFF_FLOOR_US = 200;
    static final long BACKSTOP_MS = 5000;
    static final long FLUSH_MS = 1000;
    static final int FLUSH_RECORDS = 300;
    static final int BATCH_RECORDS = 300;
    static final int SNAP_CHUNK = 200;
    static final int DISC_CHUNK = 100;
    static final int KEY_CHUNK = 200;
    static final int SAMPLE = 2048;
    static final int MAX_ZONES = 32;
    static final int ZONE_PROBE_FIRST = 20;
    static final int CUSTOMIZE_EVERY = 10;
    static final long PUSH_FAST_MS = 100;
    static final long PUSH_MS = 1000;
    static final int MAX_NOTES = 2000;
    static final int MAX_MARKS = 200;
    static final int TOP_KEYS = 50;
    /** The bytes a capture line costs besides its text: the wrapper, the endpoint, the batch's start time and speed. */
    static final int LINE_OVERHEAD = 320;
    static final int SPEED_ID = CarSensors.SPEED;
    static final int GEAR_ID = 0x00200200;
    static final int[] ZONE_PROBES = {0x1, 0x2, 0x4, 0x8, 0x10, 0x20, 0x40, 0x80, 0x100, 0x200, 0x20000000};
    /** The three acceleration sensors the whole-word filter frees. */
    static final int[] ACCEL_IDS = {0x00102E00, 0x00300C00, 0x00102D00};
    /** The signal ids of the turn lamps (VehicleSignals). */
    static final int[] TURN_IDS = {0x21051100, 0x21051200, 0x21050F00};
    /** The Cityray's sensor groups (unverified on the 7X), read in every round with the car's own ISensorGroup constants. */
    static final int[] CITYRAY_GROUPS = {0x800100, 0x800200, 0x800300, 0x800400, 0x800500, 0x800600};

    static final String BEFORE = "probe:rawBefore";
    static final String HEADER = "probe:rawHeader";
    static final String KEYS = "probe:rawKeys";
    static final String DISCOVERY = "probe:rawDiscovery";
    static final String LISTEN = "probe:rawListen";
    static final String SIGNAL = "probe:rawSignal";
    static final String ZEEKR = "probe:rawZeekr";
    static final String DIM = "probe:rawDim";
    static final String SNAP = "probe:rawSnap";
    static final String BATCH = "probe:rawBatch";
    static final String SPEED = "probe:rawSpeed";
    static final String MARK = "probe:rawMark";
    static final String MINUTE = "probe:rawMinute";
    static final String SUMMARY = "probe:rawSummary";
    static final String NOTE = "probe:rawNote";
    static final String CAP = "probe:rawCap";
    static final String BACKOFF = "probe:rawBackoff";
    static final String END = "probe:rawEnd";
    static final String ERROR = "probe:rawError";
    static final String SIGN_SEEN = "Sign seen";

    /** The byte budgets: the parts add up to the step's total. */
    static final class Limits {
        long discovery = 800_000;
        long keys = 2_400_000;
        long snapshot = 1_400_000;
        long polled = 26 * 100_000;
        long pushed = 2_000_000;
        long reserve = 6 * 100_000;
        long misc = 200_000;
        long total = 10_000_000;
        int polledPerKey = 2000;
        int pushedPerKey = 3000;
        int pushKeys = 5000;
    }

    private enum Part { DISCOVERY, KEYS, SNAPSHOT, POLLED, PUSHED, RESERVE, MISC }

    /** One getter. */
    enum Kind { FUNCTION, ZONE, CUSTOMIZE1, CUSTOMIZE_G, EVENT, VALUE, SUPPORTED, SUPPORTED_ZONE, BYTES, ARRAY, GROUP, MOUNT }

    /** What the thread may ask of the car. */
    interface Source {
        EcarxReader.Reading read(Kind kind, int id, int zone);

        EcarxReader.Reading supported(boolean sensor, int id);

        /** {@code isFunctionSupported(id, zone)}. */
        EcarxReader.Reading supportedZone(int id, int zone);

        EcarxReader.ZoneAnswer zones(int id);

        /** The car_signal discovery line (reads only, no registration). */
        String signal(RawForm form);
    }

    /** Receives raw readings from an optional read-only extra source (e.g. setting_zeekr) during Raw capture. */
    interface ExtraObserver {
        void onRead(String key, String raw, boolean fast, boolean ok);
    }

    /** Optional read-only extra source attached to a Raw capture run (e.g. setting_zeekr properties). */
    interface ExtraPoller {
        String start(ReflectGate.Listening.Sink pushSink);

        void pollFast(ExtraObserver out);

        void pollBulk(int maxReads, ExtraObserver out);

        void stop();
    }

    /** The BOOTCLASSPATH and SYSTEMSERVERCLASSPATH jars whose path names the car or a signal: the ecarx.car. class names inside them. */
    static List<String> signalClassNames() {
        List<String> out = new ArrayList<>();
        for (String var : new String[] {"BOOTCLASSPATH", "SYSTEMSERVERCLASSPATH"}) {
            String v = System.getenv(var);
            if (v == null) {
                continue;
            }
            for (String path : v.split(":")) {
                String lower = path.toLowerCase(Locale.US);
                if (lower.contains("car") || lower.contains("signal")) {
                    for (String n : Probes.dexClassNames(path)) {
                        if (n.startsWith(ReflectGate.SIGNAL_PREFIX)) {
                            out.add(n);
                        }
                    }
                }
            }
        }
        return out;
    }

    /** The real source: the reader's getters. */
    static Source over(final EcarxReader r) {
        return new Source() {
            @Override
            public EcarxReader.Reading read(Kind kind, int id, int zone) {
                switch (kind) {
                    case FUNCTION:
                        return r.function(id);
                    case ZONE:
                        return r.functionZone(id, zone);
                    case CUSTOMIZE1:
                        return r.customize1(id);
                    case CUSTOMIZE_G:
                        return r.customize(id, zone);
                    case EVENT:
                        return r.sensorEvent(id);
                    case VALUE:
                        return r.sensorValue(id);
                    case SUPPORTED:
                        return r.supportedValue(id);
                    case SUPPORTED_ZONE:
                        return r.supportedValueZone(id, zone);
                    case BYTES:
                        return r.bytes(id, zone);
                    case ARRAY:
                        return r.sensorArray(id);
                    case GROUP:
                        return r.sensorGroup(id);
                    default:
                        return r.mountAngle();
                }
            }

            @Override
            public EcarxReader.Reading supported(boolean sensor, int id) {
                return sensor ? r.sensorSupported(id) : r.functionSupported(id);
            }

            @Override
            public EcarxReader.Reading supportedZone(int id, int zone) {
                return r.functionSupportedZone(id, zone);
            }

            @Override
            public EcarxReader.ZoneAnswer zones(int id) {
                return r.functionZoneAnswer(id);
            }

            @Override
            public String signal(RawForm form) {
                return r.signalDiscovery(EcarxReader.SIGNAL_CLASSES, signalClassNames(), form);
            }
        };
    }

    /* ------------------------------------------------------------------ the id plan */

    static final class Target {
        final int id;
        final boolean sensor;
        final String name;
        final boolean fast;
        long nextSupportAt;
        boolean bytesLive;
        boolean arrayLive;
        final List<Task> fastTasks = new ArrayList<>();

        Target(int id, boolean sensor, String name, boolean fast) {
            this.id = id;
            this.sensor = sensor;
            this.name = name;
            this.fast = fast;
        }

        boolean unnamed() {
            return NavSweep.UNNAMED_KEY.equals(name);
        }
    }

    static final class Plan {
        final List<Target> targets = new ArrayList<>();
        /** Every id the catalogue gives a name (private ones too): an id outside it is unnamed. */
        final Set<Integer> namedIds = new HashSet<>();
        /** Ids never read, never kept from a callback: any name of the id is private-looking (OP-C). */
        final Set<Integer> blockedIds = new HashSet<>();
        int[] groups = CITYRAY_GROUPS;
        int named;
        int unnamed;
        int blocked;
        int fastIds;

        int idCount() {
            return targets.size();
        }
    }

    /** Whether the id belongs in the fast list: the signs, the navigation ids, the HUD ids, the charge ids, the gear, the lamps, the accelerations. */
    static boolean isFast(int id, Set<Integer> chargeDomain) {
        int group = id >>> 16;
        int item = (id >>> 8) & 0xFF;
        if (id == SPEED_ID || id == GEAR_ID || group == 0x200B || group == 0x2806 || group == 0x2808 || group == 0x5001
                || group == 0x2701 || group == 0x2702 || group == 0x2703 || group == 0x2710
                || group == 0x4000 || id == 0xA0007004) {
            return true;
        }
        if (group == SignSpeed.LIMITED_GROUP && item >= SignSpeed.LIMITED_FIRST && item <= SignSpeed.LIMITED_LAST) {
            return true;
        }
        if (chargeDomain != null && chargeDomain.contains(id)) {
            return true;
        }
        for (int a : ACCEL_IDS) {
            if (a == id) {
                return true;
            }
        }
        for (int a : TURN_IDS) {
            if (a == id) {
                return true;
            }
        }
        return false;
    }

    /**
     * Every listed reading id except the private ones, then the unnamed slots by the unnamed scan's rule, as Every value; an id that has
     * a private-looking name anywhere is left out whatever else it is called ({@code blocked}).
     */
    static Plan plan(List<Object[]> listed, UnnamedScan.Named named, Set<Integer> blocked, Set<Integer> chargeDomain, int[] groups) {
        Plan plan = new Plan();
        if (groups != null) {
            plan.groups = groups.clone();
        }
        plan.blockedIds.addAll(blocked);
        plan.namedIds.addAll(named.all);
        Set<String> seen = new HashSet<>();
        for (Object[] row : listed) {
            String name = (String) row[0];
            int id = (Integer) row[1];
            boolean sensor = (Boolean) row[2];
            plan.namedIds.add(id);
            if (Probes.isPrivateConstant(name.substring(name.indexOf('.') + 1)) || blocked.contains(id)) {
                plan.blocked++;
                continue;
            }
            if (seen.add((sensor ? "s" : "f") + id)) {
                plan.targets.add(new Target(id, sensor, name, isFast(id, chargeDomain)));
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
                    if (!namedItems.contains(id >>> 8) && !blocked.contains(id) && seen.add((sensor ? "s" : "f") + id)) {
                        plan.targets.add(new Target(id, sensor, NavSweep.UNNAMED_KEY, isFast(id, chargeDomain)));
                        plan.unnamed++;
                    }
                }
            }
        }
        for (Target t : plan.targets) {
            if (t.fast) {
                plan.fastIds++;
            }
        }
        return plan;
    }

    /* ------------------------------------------------------------------ the run */

    /** One value read: a target (null for a group or the mount angle), a getter, a zone and the capture key. */
    private static final class Task {
        final Target target;
        final Kind kind;
        final int id;
        final int zone;
        final String key;

        Task(Target target, Kind kind, int id, int zone) {
            this.target = target;
            this.kind = kind;
            this.id = id;
            this.zone = zone;
            this.key = keyOf(kind, id, zone);
        }

        boolean unnamed() {
            return target != null && target.unnamed();
        }

        boolean fast() {
            return target != null && target.fast;
        }

        /** Whether a round reads it now (round numbers start at 0). */
        boolean active(int round) {
            switch (kind) {
                case CUSTOMIZE_G:
                    return round % CUSTOMIZE_EVERY == 0;
                case BYTES:
                    return target.bytesLive;
                case ARRAY:
                    return target.arrayLive;
                case SUPPORTED:
                    return round % CUSTOMIZE_EVERY == 0;
                default:
                    return true;
            }
        }
    }

    static String keyOf(Kind kind, int id, int zone) {
        String h = VehicleSignals.hex(id);
        switch (kind) {
            case FUNCTION:
                return "ecarx:function:" + h;
            case ZONE:
                return "ecarx:function:" + h + "@" + VehicleSignals.hex(zone);
            case CUSTOMIZE1:
                return "ecarx:customize1:" + h;
            case CUSTOMIZE_G:
                return "ecarx:customize:" + h + "@" + VehicleSignals.hex(zone);
            case EVENT:
                return "ecarx:sensorEvent:" + h;
            case VALUE:
                return "ecarx:sensorValue:" + h;
            case SUPPORTED:
                return "ecarx:supportedValue:" + h;
            case SUPPORTED_ZONE:
                return "ecarx:supportedValue:" + h + "@" + VehicleSignals.hex(zone);
            case BYTES:
                return "ecarx:bytes:" + h + "@" + VehicleSignals.hex(zone);
            case ARRAY:
                return "ecarx:array:" + h;
            case GROUP:
                return "ecarx:group:" + h;
            default:
                return "ecarx:mount";
        }
    }

    /** What a polled key last said. */
    private static final class Last {
        String raw;
        int records;
    }

    /** What a pushed key last said and what it is holding back. */
    private static final class PushState {
        final int k;
        final boolean fast;
        String last;
        long lastWriteAt = Long.MIN_VALUE / 2;
        String held;
        long heldAt;
        /** How many pushes the held value stands for (itself included). */
        int heldPushes;
        int records;
        long in;

        PushState(int k, boolean fast) {
            this.k = k;
            this.fast = fast;
        }
    }

    /** One record waiting to be written: a polled change or a pushed value. */
    private static final class Rec {
        final long at;
        final int k;
        final String raw;
        final int n;
        final boolean pushed;
        final boolean fast;

        Rec(long at, int k, String raw, int n, boolean pushed, boolean fast) {
            this.at = at;
            this.k = k;
            this.raw = raw;
            this.n = n;
            this.pushed = pushed;
            this.fast = fast;
        }
    }

    /** What one flush writes, taken from the pending lists. */
    private static final class Pending {
        final List<String> keyChunks = new ArrayList<>();
        final List<int[]> keyRanges = new ArrayList<>();
        final List<String[]> disc = new ArrayList<>();
        final List<Object[]> discRows = new ArrayList<>();
        final List<Object[]> snap = new ArrayList<>();
        final List<Rec> recs = new ArrayList<>();
        final List<long[]> speeds = new ArrayList<>();
        final List<String> speedTexts = new ArrayList<>();
        String kmh;
    }

    private static final class Counts {
        int reads;
        int supportAsks;
        int zoneAsks;
        int changes;
        int failures;
        int slow;
        int threw;
        int fastSlots;
        int fastLate;
        int fastSkipped;
        long busyMs;
        long pushIn;
        int pushWritten;

        void add(Counts o) {
            reads += o.reads;
            supportAsks += o.supportAsks;
            zoneAsks += o.zoneAsks;
            changes += o.changes;
            failures += o.failures;
            slow += o.slow;
            threw += o.threw;
            fastSlots += o.fastSlots;
            fastLate += o.fastLate;
            fastSkipped += o.fastSkipped;
            busyMs += o.busyMs;
            pushIn += o.pushIn;
            pushWritten += o.pushWritten;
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
    private final Limits limits;
    private final RawForm form;
    private final RawListen listen;
    private static final class AttachedExtra {
        final String endpoint;
        final ExtraPoller poller;

        AttachedExtra(String endpoint, ExtraPoller poller) {
            this.endpoint = endpoint;
            this.poller = poller;
        }
    }

    private final List<AttachedExtra> extras = new ArrayList<>();
    private volatile boolean extraStopped;
    private long startedAt;

    private final Task speedTask = new Task(null, Kind.VALUE, SPEED_ID, 0);
    private final Task gearTask = new Task(null, Kind.EVENT, GEAR_ID, 0);
    private final List<Task> work = new ArrayList<>();
    private final Set<String> taskKeys = new HashSet<>();
    private final List<Target> fastTargets = new ArrayList<>();
    private final ArrayDeque<Object[]> discQueue = new ArrayDeque<>();
    private final List<Target> firstProbed = new ArrayList<>();

    /** Scheduler thread only. */
    private long startMono;
    private long nextWorkAt;
    private long fastDue;
    private int fastCursor;
    private int cursor;
    private int round;
    private long roundStart;
    private int supportCursor;
    private boolean lastWasQuestion;
    private long nextSummaryAt;
    private long minuteEnd;
    private int minuteNo;
    private final long[] sample = new long[SAMPLE];
    private int sampleN;
    private long firstMedianUs = -1;
    private boolean backedOff;
    private boolean discDone;
    private boolean discDoneAtMinuteStart;
    private boolean registered;
    private long seed = 12345;
    private long lastReadEnd;
    private double lastKmh = Double.NaN;
    private long lastKmhAt;
    private long lastFlushAt;
    private int zoneProbed;
    private boolean zoneProbeWorked;
    private boolean zoneFallback;
    private final Map<String, Long> noteAt = new HashMap<>();

    /** Shared with the pushes' bookkeeping and the end: never held across a read of the car or a call to the host. */
    private final Object data = new Object();
    private final Map<String, Integer> keyIndex = new HashMap<>();
    private final List<String> keyList = new ArrayList<>();
    private int keysFlushed;
    private long keyBytes;
    private final Map<String, Last> last = new HashMap<>();
    private final Map<String, PushState> pushStates = new LinkedHashMap<>();
    private final List<Rec> recs = new ArrayList<>();
    private final List<Object[]> snapPending = new ArrayList<>();
    private final Map<String, List<Object[]>> discPending = new LinkedHashMap<>();
    private final List<long[]> speedPending = new ArrayList<>();
    private final List<String> speedPendingText = new ArrayList<>();

    /** Written inside the host's lock only (the session lock serialises {@code write}). */
    private final BitSet keyWritten = new BitSet();

    /** Counters and budgets: a leaf lock. */
    private final Object stats = new Object();
    private boolean closed;
    private boolean ended;
    private Counts win = new Counts();
    private final Counts tot = new Counts();
    private final long[] used = new long[Part.values().length];
    private final boolean[] capSaid = new boolean[Part.values().length + 1];
    private final List<String> capLines = new ArrayList<>();
    private long totalBytes;
    private int discKeys;
    private int rounds;
    private long lastRoundMs;
    private long maxRoundMs;
    private int bulkTicks;
    private int drainOnlyTicks;
    private int notes;
    private int notesSuppressed;
    private int marks;
    private int summaries;
    private int minutes;
    private long snapProduced;
    private long snapWritten;
    private long snapDropped;
    private long snapDroppedKey;
    private long chgProduced;
    private long chgWritten;
    private long chgDroppedKeyCap;
    private long chgDroppedBudget;
    private long chgDroppedKey;
    private long pushIn;
    private long pushWritten;
    private long pushSame;
    private long pushReplaced;
    private long pushBlocked;
    private long pushKeyCapNew;
    private long pushDroppedKeyCap;
    private long pushDroppedBudget;
    private long pushDroppedKey;
    private long discRows2;
    private long discDropped;
    private long zonesCapped;
    private long zoneProbeAsks;
    private boolean unregisteredLogged;

    RawCapture(Capture capture, GuidedSession.Clock wall, GuidedSession.Clock mono, String stepId, Source src, Plan plan, String before,
            long limitMs, NavSweep.Scheduler scheduler, NavSweep.Host host, RawListen listen, byte[] salt) {
        this(capture, wall, mono, stepId, src, plan, before, limitMs, scheduler, host, listen, salt, new Limits());
    }

    /** As above with the budgets given (tests only: the real ones are {@link Limits}'s defaults). */
    RawCapture(Capture capture, GuidedSession.Clock wall, GuidedSession.Clock mono, String stepId, Source src, Plan plan, String before,
            long limitMs, NavSweep.Scheduler scheduler, NavSweep.Host host, RawListen listen, byte[] salt, Limits limits) {
        this.capture = capture;
        this.wall = wall;
        this.mono = mono;
        this.stepId = stepId;
        this.src = src;
        this.plan = plan;
        this.before = before;
        this.limitMs = limitMs;
        this.scheduler = scheduler;
        this.host = host;
        this.listen = listen;
        this.limits = limits;
        this.form = new RawForm(salt);
        this.startedAt = wall.now();
        for (Target t : plan.targets) {
            if (t.sensor) {
                addTask(t, Kind.EVENT, 0, true);
                addTask(t, Kind.VALUE, 0, true);
                addTask(t, Kind.ARRAY, 0, false);
            } else {
                addTask(t, Kind.FUNCTION, 0, true);
                addTask(t, Kind.CUSTOMIZE1, 0, true);
                addTask(t, Kind.CUSTOMIZE_G, EcarxReader.ZONE_GLOBAL, false);
                addTask(t, Kind.BYTES, EcarxReader.ZONE_GLOBAL, true);
                if (!t.unnamed()) {
                    addTask(t, Kind.SUPPORTED, 0, false);
                }
                t.bytesLive = (t.id >>> 16) == 0x5001;
            }
            if (t.fast) {
                fastTargets.add(t);
            }
        }
        for (int g : plan.groups) {
            Task task = new Task(null, Kind.GROUP, g, 0);
            if (taskKeys.add(task.key)) {
                work.add(task);
            }
        }
    }

    private void addTask(Target t, Kind kind, int zone, boolean fastToo) {
        Task task = new Task(t, kind, t.id, zone);
        if (taskKeys.add(task.key)) {
            work.add(task);
            if (fastToo) {
                t.fastTasks.add(task);
            }
        }
    }

    /* ------------------------------------------------------------------ accessors */

    RawForm rawForm() {
        return form;
    }

    /** Attaches an optional read-only extra poller (e.g. setting_zeekr) before {@link #begin()}. */
    void withExtra(ExtraPoller extra) {
        withExtra(ZEEKR, extra);
    }

    /** Attaches an optional read-only extra poller under {@code endpoint} (e.g. {@link #DIM}) before {@link #begin()}. */
    void withExtra(String endpoint, ExtraPoller extra) {
        if (extra != null) {
            extras.add(new AttachedExtra(endpoint, extra));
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

    long pushedWritten() {
        synchronized (stats) {
            return pushWritten;
        }
    }

    long changesWritten() {
        synchronized (stats) {
            return chgWritten;
        }
    }

    long bytesWritten() {
        synchronized (stats) {
            return totalBytes;
        }
    }

    long used(String part) {
        synchronized (stats) {
            return used[Part.valueOf(part).ordinal()];
        }
    }

    boolean backedOff() {
        return backedOff;
    }

    /** The line the screen shows under the readings while it runs. */
    String liveText() {
        synchronized (stats) {
            if (win.reads + tot.reads == 0) {
                return "Starting… " + plan.idCount() + " ids chosen.";
            }
            return String.format(Locale.US, "Raw capture: %d ids · round %d · %d changes, %d pushed", plan.idCount(), rounds,
                    chgWritten, pushWritten);
        }
    }

    /* ------------------------------------------------------------------ start, stop, fail */

    /** The before answer and the header, then the first tick, now. Called once, after the step has started. */
    void begin() {
        startedAt = wall.now();
        startMono = mono.now();
        roundStart = startMono;
        nextSummaryAt = startMono + SUMMARY_MS;
        minuteEnd = startMono + MINUTE_MS;
        nextWorkAt = startMono;
        fastDue = startMono;
        lastFlushAt = startMono;
        int n = plan.targets.size();
        for (int i = 0; i < n; i++) {
            plan.targets.get(i).nextSupportAt = startMono + i * SUPPORT_MS / n;
        }
        for (Target t : plan.targets) {
            if (!t.unnamed()) {
                discQueue.add(new Object[] {t, Boolean.FALSE});
            }
        }
        discQueue.add(new Object[] {null, Boolean.FALSE});
        final String beforeText = Json.obj().put("question", GuidedSession.SIGN_BEFORE_QUESTION).put("answer", before).toString();
        final String header = headerText();
        if (!host.whileRunning(new Runnable() {
            @Override
            public void run() {
                emit(Part.MISC, BEFORE, beforeText, false);
                emit(Part.MISC, HEADER, header, false);
            }
        })) {
            finishNow();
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

    /**
     * The step ended (any thread, the UI's included): nothing more is read or written. The listeners go inert at once; they are taken
     * off the car by the scheduler's thread, once, whichever of this, the tick or the backstop gets there first.
     */
    void close() {
        synchronized (stats) {
            closed = true;
        }
        if (listen == null) {
            scheduler.stop();
            return;
        }
        listen.close();
        scheduler.run(0, new Runnable() {
            @Override
            public void run() {
                unregisterOnce();
                scheduler.stop();
            }
        });
    }

    /** On the scheduler's thread: close, take the listeners off the car and stop. */
    private void finishNow() {
        synchronized (stats) {
            closed = true;
        }
        unregisterOnce();
        scheduler.stop();
    }

    private void unregisterOnce() {
        if (listen != null) {
            listen.unregister();
        }
        if (extras.size() > 0 && !extraStopped) {
            extraStopped = true;
            for (AttachedExtra ae : extras) {
                try {
                    ae.poller.stop();
                } catch (Throwable ignored) {
                    // already disconnected
                }
            }
        }
    }

    private void fail(Throwable t) {
        final String text = EcarxReader.describe(t);
        try {
            host.whileRunning(new Runnable() {
                @Override
                public void run() {
                    emit(Part.MISC, ERROR, text, false);
                }
            });
        } catch (Throwable ignored) {
            // the step closes whatever the host did
        }
        finishNow();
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
        Json.Arr probes = Json.arr();
        for (int z : ZONE_PROBES) {
            probes.add(VehicleSignals.hex(z));
        }
        Json.Arr decode = Json.arr();
        for (int id : RawForm.DECODE_IDS) {
            decode.add(VehicleSignals.hex(id));
        }
        return Json.obj().put("rawFormat", FORMAT).put("beforeQuestion", GuidedSession.SIGN_BEFORE_QUESTION).put("beforeAnswer", before)
                .put("limitMs", limitMs).put("idCount", plan.idCount()).put("namedIds", plan.named).put("unnamedIds", plan.unnamed)
                .put("blockedIds", plan.blocked).put("fastListIds", plan.fastIds).put("fastSlotIds", FAST_IDS_PER_SLOT)
                .put("fastSlotNote", "ids per second, each read by all its fast getters")
                .put("workMs", WORK_MS).put("restMs", REST_MS).put("backoffRestMs", BACKOFF_REST_MS)
                .put("dutyPercent", 60).put("backoffDutyPercent", 30)
                .put("backoffRule", "median read time of a minute above twice the first clean minute's after discovery (floor "
                        + BACKOFF_FLOOR_US + " us)")
                .put("zoneProbes", probes).put("maxZones", MAX_ZONES).put("decodeIds", decode)
                .put("groups", plan.groups.length).put("customizeEvery", CUSTOMIZE_EVERY)
                .put("limits", Json.obj().put("discovery", limits.discovery).put("keys", limits.keys).put("snapshot", limits.snapshot)
                        .put("polled", limits.polled).put("pushed", limits.pushed).put("reserve", limits.reserve).put("misc", limits.misc)
                        .put("total", limits.total).put("polledPerKey", limits.polledPerKey).put("pushedPerKey", limits.pushedPerKey)
                        .put("pushKeys", limits.pushKeys))
                .put("queue", RawListen.QUEUE).put("listen", listen != null).toString();
    }

    /* ------------------------------------------------------------------ one tick */

    private void tick() {
        if (over()) {
            finishNow();
            return;
        }
        long now = mono.now();
        if (now > startMono + limitMs + BACKSTOP_MS) {
            finishNow();
            return;
        }
        if (!registered) {
            registered = true;
            register();
            signal();
            startExtra();
        }
        if (now >= minuteEnd) {
            minuteEnded(now);
        }
        if (now >= nextSummaryAt) {
            summarise(now);
        }
        boolean drainOnly = false;
        if (listen != null) {
            drainOnly = listen.queued() > RawListen.QUEUE / 2;
            drainPushes();
            if (drainOnly) {
                synchronized (stats) {
                    drainOnlyTicks++;
                }
            }
        }
        heldDue(mono.now(), false);
        if (now >= nextWorkAt) {
            long workStart = now;
            while (true) {
                if (over()) {
                    finishNow();
                    return;
                }
                long t = mono.now();
                if (t >= fastDue) {
                    fastSlot(t);
                    continue;
                }
                if (t - workStart >= WORK_MS || drainOnly || !readOne(t)) {
                    break;
                }
            }
            if (!drainOnly && extras.size() > 0 && !over()) {
                pollExtraBulk();
            }
            long end = mono.now();
            long len = end - workStart;
            synchronized (stats) {
                win.busyMs += len;
                if (!drainOnly) {
                    bulkTicks++;
                }
            }
            nextWorkAt = end + Math.max(len, WORK_MS) * (backedOff ? BACKOFF_REST_MS : REST_MS) / WORK_MS;
        } else if (mono.now() >= fastDue) {
            fastSlot(mono.now());
        }
        if (!flush(false)) {
            finishNow();
            return;
        }
        long after = mono.now();
        schedule(Math.max(0, Math.min(nextWorkAt, fastDue) - after));
    }

    /** At the first tick, on this thread: the listeners' registration, and its line. */
    private void register() {
        if (listen == null) {
            host.whileRunning(new Runnable() {
                @Override
                public void run() {
                    emit(Part.DISCOVERY, LISTEN, Json.obj().put("status", "no listeners (no interface)").toString(), false);
                }
            });
            return;
        }
        List<Integer> sensors = new ArrayList<>();
        List<Integer> functions = new ArrayList<>();
        for (Target t : plan.targets) {
            if (!t.unnamed()) {
                (t.sensor ? sensors : functions).add(t.id);
            }
        }
        final String line = listen.register(sensors, functions);
        host.whileRunning(new Runnable() {
            @Override
            public void run() {
                emit(Part.DISCOVERY, LISTEN, line, false);
            }
        });
    }

    /** car_signal: discovery only (a registered callback needs a filter object the gate cannot build). One line. */
    private void signal() {
        String text;
        try {
            text = src.signal(form);
        } catch (ReflectGate.Refusal e) {
            throw e;
        } catch (Throwable t) {
            text = Json.obj().put("status", "error: " + EcarxReader.describe(t)).toString();
        }
        final String line = text;
        host.whileRunning(new Runnable() {
            @Override
            public void run() {
                emit(Part.DISCOVERY, SIGNAL, line, false);
            }
        });
    }

    private final ExtraObserver extraObserver = new ExtraObserver() {
        @Override
        public void onRead(String key, String raw, boolean fast, boolean ok) {
            synchronized (stats) {
                win.reads++;
                if (!ok) {
                    win.failures++;
                }
            }
            observe(key, raw, fast);
        }
    };

    private void startExtra() {
        for (final AttachedExtra ae : extras) {
            String text;
            try {
                text = ae.poller.start(listen);
            } catch (ReflectGate.Refusal e) {
                throw e;
            } catch (Throwable t) {
                text = Json.obj().put("status", "error: " + EcarxReader.describe(t)).toString();
            }
            final String line = text;
            host.whileRunning(new Runnable() {
                @Override
                public void run() {
                    emit(Part.DISCOVERY, ae.endpoint, line, false);
                }
            });
        }
    }

    private void pollExtraBulk() {
        for (AttachedExtra ae : extras) {
            if (over()) {
                return;
            }
            try {
                ae.poller.pollBulk(24, extraObserver);
            } catch (ReflectGate.Refusal e) {
                throw e;
            } catch (Throwable t) {
                threw(ae.endpoint + ":bulk", EcarxReader.describe(t));
            }
        }
    }

    /* ------------------------------------------------------------------ the fast list */

    /** Speed first, then the gear, then the next slice of the fast list: at most {@link #FAST_IDS_PER_SLOT} ids, round-robin. */
    private void fastSlot(long start) {
        long due = fastDue;
        long late = start - due;
        fastDue = due + FAST_MS;
        int skipped = 0;
        long cur = mono.now();
        while (fastDue <= cur) {
            fastDue += FAST_MS;
            skipped++;
        }
        synchronized (stats) {
            win.fastSlots++;
            win.fastSkipped += skipped;
            if (late > LATE_MS) {
                win.fastLate++;
            }
        }
        if (late > LATE_MS) {
            note("fastLate", "fast slot came " + late + " ms after its time");
        }
        readTask(speedTask, true);
        readTask(gearTask, false);
        int n = fastTargets.size();
        for (int i = 0; i < Math.min(n, FAST_IDS_PER_SLOT); i++) {
            Target t = fastTargets.get(fastCursor);
            fastCursor = (fastCursor + 1) % n;
            for (Task task : t.fastTasks) {
                if (task.active(round) || task.kind == Kind.BYTES && t.bytesLive) {
                    readTask(task, false);
                }
            }
        }
        for (AttachedExtra ae : extras) {
            if (over()) {
                return;
            }
            try {
                ae.poller.pollFast(extraObserver);
            } catch (ReflectGate.Refusal e) {
                throw e;
            } catch (Throwable t) {
                threw(ae.endpoint + ":fast", EcarxReader.describe(t));
            }
        }
    }

    /* ------------------------------------------------------------------ one read of the round */

    private boolean readOne(long now) {
        boolean questionNext = !lastWasQuestion;
        lastWasQuestion = false;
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
        if (!discQueue.isEmpty()) {
            discover(discQueue.poll());
            if (discQueue.isEmpty()) {
                discDone = true;
            }
            return true;
        }
        int size = work.size();
        for (int k = 0; k < size; k++) {
            if (cursor >= work.size()) {
                cursor = 0;
                roundEnded(mono.now());
            }
            Task task = work.get(cursor++);
            if (task.active(round)) {
                readTask(task, false);
                if (cursor >= work.size()) {
                    cursor = 0;
                    roundEnded(mono.now());
                }
                return true;
            }
        }
        return false;
    }

    private EcarxReader.Reading safeRead(Kind kind, int id, int zone, String key) {
        try {
            return src.read(kind, id, zone);
        } catch (ReflectGate.Refusal e) {
            throw e;
        } catch (Throwable t) {
            EcarxReader.Reading r = new EcarxReader.Reading(null, EcarxReader.describe(t), 0);
            threw(key, r.text());
            return r;
        }
    }

    private String render(boolean unnamed, int id, EcarxReader.Reading r) {
        if (!r.ok()) {
            String e = r.error;
            return "!" + (e.length() > 160 ? e.substring(0, 160) : e);
        }
        return form.of(r.raw, unnamed, id);
    }

    private void readTask(Task task, boolean speed) {
        long t0 = mono.now();
        EcarxReader.Reading r = safeRead(task.kind, task.id, task.zone, task.key);
        long took = timed(r, t0);
        synchronized (stats) {
            win.reads++;
            if (!r.ok()) {
                win.failures++;
            }
        }
        slowCheck(task.key, took);
        String raw = render(task.unnamed(), task.id, r);
        if (speed) {
            speedRead(r);
        }
        observe(task.key, raw, task.fast() || task == speedTask || task == gearTask);
    }

    private void speedRead(EcarxReader.Reading r) {
        if (!r.ok() || r.raw == null || !(r.raw.getClass() == Float.class || r.raw.getClass() == Double.class)) {
            note("speedFailed", r.ok() ? "speed is not a number" : "read failed: " + r.text());
            return;
        }
        double v = ((Number) r.raw).doubleValue();
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            note("speedFailed", "not a number: " + r.value);
            return;
        }
        lastKmh = v * SignSpeed.KMH_PER_MPS;
        lastKmhAt = wall.now();
        synchronized (data) {
            speedPending.add(new long[] {lastKmhAt});
            speedPendingText.add(kmhText());
        }
    }

    private String kmhText() {
        return Double.isNaN(lastKmh) ? null : String.format(Locale.US, "%.2f", lastKmh);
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
        observe(key, render(false, t.id, r), false);
    }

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
                emit(Part.MISC, NOTE, line, false);
            }
        });
    }

    private void roundEnded(long now) {
        synchronized (stats) {
            rounds++;
            lastRoundMs = now - roundStart;
            maxRoundMs = Math.max(maxRoundMs, lastRoundMs);
        }
        roundStart = now;
        round++;
    }

    /* ------------------------------------------------------------------ discovery */

    /** One unit of the discovery pass: a named target (all its discovery reads), or, with a null target, the groups and the mount angle. */
    private void discover(Object[] unit) {
        Target t = (Target) unit[0];
        boolean zonesOnly = (Boolean) unit[1];
        if (t == null) {
            for (int g : plan.groups) {
                discRead("group", Kind.GROUP, null, g, 0);
            }
            discRead("mount", Kind.MOUNT, null, 0, 0);
            return;
        }
        if (t.sensor) {
            EcarxReader.Reading r = discRead("array", Kind.ARRAY, t, t.id, 0);
            t.arrayLive = r != null && r.ok() && r.raw != null;
            return;
        }
        int[] zones = discoverZones(t);
        if (zonesOnly) {
            return;
        }
        discRead("supportedValues", Kind.SUPPORTED, t, t.id, 0);
        for (int z : zones) {
            discRead("supportedValues", Kind.SUPPORTED_ZONE, t, t.id, z);
        }
        if ((t.id >>> 16) != 0x5001) {
            EcarxReader.Reading b = discRead("bytes", Kind.BYTES, t, t.id, EcarxReader.ZONE_GLOBAL);
            t.bytesLive = b != null && b.ok() && b.raw != null && !(b.raw instanceof byte[] && ((byte[]) b.raw).length == 0);
        } else {
            discRead("bytes", Kind.BYTES, t, t.id, EcarxReader.ZONE_GLOBAL);
        }
        discRead("float2", Kind.CUSTOMIZE_G, t, t.id, EcarxReader.ZONE_GLOBAL);
    }

    private EcarxReader.Reading discRead(String kind, Kind k, Target t, int id, int zone) {
        String key = keyOf(k, id, zone);
        long t0 = mono.now();
        EcarxReader.Reading r = safeRead(k, id, zone, key);
        timed(r, t0);
        synchronized (stats) {
            win.reads++;
            if (!r.ok()) {
                win.failures++;
            }
        }
        discRow(kind, key, render(t != null && t.unnamed(), id, r));
        return r;
    }

    private void discRow(String kind, String key, String raw) {
        synchronized (data) {
            int k = keyFor(key, true);
            if (k < 0) {
                synchronized (stats) {
                    discDropped++;
                }
                return;
            }
            List<Object[]> rows = discPending.get(kind);
            if (rows == null) {
                rows = new ArrayList<>();
                discPending.put(kind, rows);
            }
            rows.add(new Object[] {k, raw});
            synchronized (stats) {
                discRows2++;
            }
        }
    }

    /** The zones of one function: what it says, else the probe list, else a read per zone. Returns the zones to read each round. */
    private int[] discoverZones(Target t) {
        long t0 = mono.now();
        EcarxReader.ZoneAnswer za;
        try {
            za = src.zones(t.id);
        } catch (ReflectGate.Refusal e) {
            throw e;
        } catch (Throwable e) {
            za = new EcarxReader.ZoneAnswer(new int[0], null, EcarxReader.describe(e));
            threw("ecarx:zones:" + VehicleSignals.hex(t.id), za.error);
        }
        recordTime((mono.now() - t0) * 1000);
        synchronized (stats) {
            win.zoneAsks++;
        }
        StringBuilder list = new StringBuilder();
        for (int z : za.zones) {
            list.append(list.length() == 0 ? "" : ",").append(VehicleSignals.hex(z));
        }
        discRow("zones", "ecarx:zones:" + VehicleSignals.hex(t.id),
                za.error != null ? "!" + za.error : "z:" + (za.rawType == null ? "n" : za.rawType) + ":" + za.zones.length + ":[" + list + "]");
        int[] zones = za.zones;
        if (zones.length > MAX_ZONES) {
            synchronized (stats) {
                zonesCapped += zones.length - MAX_ZONES;
            }
            discRow("zones", "ecarx:zonesCapped:" + VehicleSignals.hex(t.id), "i:" + (zones.length - MAX_ZONES));
            zones = java.util.Arrays.copyOf(zones, MAX_ZONES);
        }
        if (zones.length == 0) {
            zones = probeZones(t);
        }
        for (int z : zones) {
            addZoneTask(t, z);
        }
        return zones;
    }

    private void addZoneTask(Target t, int zone) {
        Task task = new Task(t, Kind.ZONE, t.id, zone);
        if (taskKeys.add(task.key)) {
            work.add(task);
        }
    }

    private int[] probeZones(Target t) {
        List<Integer> found = new ArrayList<>();
        if (zoneFallback) {
            EcarxReader.Reading base = safeRead(Kind.FUNCTION, t.id, 0, keyOf(Kind.FUNCTION, t.id, 0));
            String baseRaw = render(false, t.id, base);
            for (int z : ZONE_PROBES) {
                EcarxReader.Reading r = safeRead(Kind.ZONE, t.id, z, keyOf(Kind.ZONE, t.id, z));
                String raw = render(false, t.id, r);
                synchronized (stats) {
                    zoneProbeAsks++;
                }
                if (r.ok() && !raw.equals("i:255") && !raw.equals("i:-1") && !raw.equals("l:-1") && !raw.equals(baseRaw)) {
                    found.add(z);
                    discRow("zones", keyOf(Kind.ZONE, t.id, z), raw);
                }
            }
        } else {
            boolean answered = false;
            for (int z : ZONE_PROBES) {
                EcarxReader.Reading r;
                try {
                    r = src.supportedZone(t.id, z);
                } catch (ReflectGate.Refusal e) {
                    throw e;
                } catch (Throwable e) {
                    r = new EcarxReader.Reading(null, EcarxReader.describe(e), 0);
                }
                synchronized (stats) {
                    zoneProbeAsks++;
                }
                answered |= r.ok();
                if (EcarxReader.saysSupported(r)) {
                    found.add(z);
                    discRow("zones", "ecarx:zoneSupported:" + VehicleSignals.hex(t.id) + "@" + VehicleSignals.hex(z), render(false, t.id, r));
                }
            }
            zoneProbed++;
            zoneProbeWorked |= answered;
            if (firstProbed.size() < ZONE_PROBE_FIRST) {
                firstProbed.add(t);
            }
            if (zoneProbed == ZONE_PROBE_FIRST && !zoneProbeWorked) {
                // the two-argument question is no use on this car: read a value per zone, and again for the first twenty
                zoneFallback = true;
                note("zoneFallback", "isFunctionSupported(id, zone) gave no answer for the first " + ZONE_PROBE_FIRST + " ids; reading a value per zone");
                for (Target again : firstProbed) {
                    discQueue.add(new Object[] {again, Boolean.TRUE});
                }
            }
        }
        int[] out = new int[found.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = found.get(i);
        }
        return out;
    }

    /* ------------------------------------------------------------------ values, keys and changes */

    /** The key's index in the key table, assigning one; -1 when the table is full. Call under {@code data}. */
    private int keyFor(String key) {
        return keyFor(key, false);
    }

    /**
     * Assigns a key table index under {@code data}. Static discovery-only keys are capped at 25 % of {@link Limits#keys}
     * so zone/supportedValue metadata can never starve live snapshots, polled changes or pushed callbacks.
     */
    private int keyFor(String key, boolean discovery) {
        Integer have = keyIndex.get(key);
        if (have != null) {
            return have;
        }
        long cost = key.length() + 8;
        if (discovery && keyBytes + cost > limits.keys / 4) {
            return -1;
        }
        if (keyBytes + cost > limits.keys) {
            capNote(Part.KEYS, "key table full: records of new keys are dropped and counted");
            return -1;
        }
        keyBytes += cost;
        keyIndex.put(key, keyList.size());
        keyList.add(key);
        return keyList.size() - 1;
    }

    /** The first value of a polled key goes in the snapshot; later only a different raw text is a change. */
    private void observe(String key, String raw, boolean fast) {
        synchronized (data) {
            Last l = last.get(key);
            long at = wall.now();
            if (l == null) {
                l = new Last();
                l.raw = raw;
                last.put(key, l);
                int k = keyFor(key);
                synchronized (stats) {
                    snapProduced++;
                    if (k < 0) {
                        snapDroppedKey++;
                    }
                }
                if (k >= 0) {
                    snapPending.add(new Object[] {k, raw});
                }
                return;
            }
            if (l.raw.equals(raw)) {
                return;
            }
            l.raw = raw;
            int k = keyFor(key);
            synchronized (stats) {
                chgProduced++;
                win.changes++;
                if (k < 0) {
                    chgDroppedKey++;
                    return;
                }
                if (l.records >= limits.polledPerKey) {
                    chgDroppedKeyCap++;
                    return;
                }
            }
            l.records++;
            recs.add(new Rec(at, k, raw, 0, false, fast));
        }
    }

    /* ------------------------------------------------------------------ pushes */

    private void drainPushes() {
        List<ReflectGate.Listening.Push> got = listen.drain(RawListen.DRAIN);
        for (ReflectGate.Listening.Push p : got) {
            handlePush(p);
        }
    }

    private static boolean isInt(Object o) {
        return o != null && o.getClass() == Integer.class;
    }

    /** {@code push:<method>:<hex id>[@<hex zone>]}: the first argument an int is the id, a second one (with three or more) the zone. */
    private void handlePush(ReflectGate.Listening.Push p) {
        synchronized (stats) {
            pushIn++;
            win.pushIn++;
        }
        Object[] a = p.args;
        boolean hasId = a.length > 0 && isInt(a[0]);
        int id = hasId ? (Integer) a[0] : 0;
        boolean hasZone = hasId && a.length >= 3 && isInt(a[1]);
        if (hasId && plan.blockedIds.contains(id)) {
            synchronized (stats) {
                pushBlocked++;
            }
            return;
        }
        boolean unnamed = hasId && !plan.namedIds.contains(id);
        StringBuilder v = new StringBuilder();
        for (int i = hasZone ? 2 : hasId ? 1 : 0; i < a.length; i++) {
            v.append(v.length() == 0 ? "" : ";").append(form.of(a[i], unnamed, id));
        }
        String key = "push:" + p.method + ":" + (hasId ? VehicleSignals.hex(id) : "-") + (hasZone ? "@" + VehicleSignals.hex((Integer) a[1]) : "");
        String raw = v.toString();
        long now = mono.now();
        synchronized (data) {
            PushState st = pushStates.get(key);
            if (st == null) {
                if (pushStates.size() >= limits.pushKeys) {
                    synchronized (stats) {
                        pushKeyCapNew++;
                    }
                    return;
                }
                int k = keyFor(key);
                if (k < 0) {
                    synchronized (stats) {
                        pushDroppedKey++;
                    }
                    return;
                }
                boolean fast = hasId && (isFast(id, null) || fastIdsHas(id));
                st = new PushState(k, fast);
                pushStates.put(key, st);
            }
            st.in++;
            if (raw.equals(st.last)) {
                synchronized (stats) {
                    pushSame++;
                    if (st.held != null) {
                        pushReplaced += st.heldPushes;
                    }
                }
                st.held = null;
                st.heldPushes = 0;
                return;
            }
            if (st.held != null) {
                synchronized (stats) {
                    pushReplaced++;
                }
                st.heldPushes++;
                st.held = raw;
                st.heldAt = now;
                return;
            }
            st.held = raw;
            st.heldAt = now;
            st.heldPushes = 1;
            long interval = st.fast ? PUSH_FAST_MS : PUSH_MS;
            if (now - st.lastWriteAt >= interval) {
                emitHeld(key, st, now);
            }
        }
    }

    private boolean fastIdsHas(int id) {
        for (Target t : fastTargets) {
            if (t.id == id) {
                return true;
            }
        }
        return false;
    }

    /** Writes the held value of every key whose interval has passed (or all of them, at the end). */
    private void heldDue(long now, boolean all) {
        synchronized (data) {
            for (Map.Entry<String, PushState> e : pushStates.entrySet()) {
                PushState st = e.getValue();
                if (st.held != null && (all || now - st.lastWriteAt >= (st.fast ? PUSH_FAST_MS : PUSH_MS))) {
                    emitHeld(e.getKey(), st, now);
                }
            }
        }
    }

    /** Under {@code data}: the held value becomes a record (or a counted drop at the key's ceiling). */
    private void emitHeld(String key, PushState st, long now) {
        int replaced = st.heldPushes - 1;
        String raw = st.held;
        st.held = null;
        st.heldPushes = 0;
        st.last = raw;
        st.lastWriteAt = now;
        synchronized (stats) {
            if (st.records >= limits.pushedPerKey) {
                pushDroppedKeyCap++;
                return;
            }
        }
        st.records++;
        recs.add(new Rec(wall.now(), st.k, raw, replaced, true, st.fast));
    }

    /* ------------------------------------------------------------------ writing */

    private static long esc(String s) {
        long n = s.length();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\' || c < 0x20) {
                n++;
            }
        }
        return n;
    }

    /** Whether {@code size} more bytes fit the part (the reserve takes a fast record when its part is full) and the step's total. */
    private boolean charge(Part part, long size, boolean fast) {
        synchronized (stats) {
            if (ended) {
                return false;
            }
            if (totalBytes + size > limits.total) {
                capLocked(Part.MISC, "total", "the step's total budget is full: only the end line follows");
                return false;
            }
            if (used[part.ordinal()] + size <= capOf(part)) {
                used[part.ordinal()] += size;
                totalBytes += size;
                return true;
            }
            if (fast && (part == Part.POLLED || part == Part.PUSHED) && used[Part.RESERVE.ordinal()] + size <= limits.reserve) {
                used[Part.RESERVE.ordinal()] += size;
                totalBytes += size;
                return true;
            }
            capLocked(part, part.name().toLowerCase(Locale.US), part.name().toLowerCase(Locale.US) + " budget is full: "
                    + (part == Part.POLLED || part == Part.PUSHED ? "other keys stop, fast keys go on into the reserve" : "no more of this part"));
            return false;
        }
    }

    private long capOf(Part p) {
        switch (p) {
            case DISCOVERY:
                return limits.discovery;
            case KEYS:
                return limits.keys;
            case SNAPSHOT:
                return limits.snapshot;
            case POLLED:
                return limits.polled;
            case PUSHED:
                return limits.pushed;
            case RESERVE:
                return limits.reserve;
            default:
                return limits.misc;
        }
    }

    private void capLocked(Part flag, String name, String text) {
        int slot = name.equals("total") ? Part.values().length : flag.ordinal();
        if (capSaid[slot]) {
            return;
        }
        capSaid[slot] = true;
        capLines.add(Json.obj().put("part", name).put("bytes", totalBytes).put("total", limits.total).put("text", text).toString());
    }

    private void capNote(Part part, String text) {
        synchronized (stats) {
            capLocked(part, part.name().toLowerCase(Locale.US), text);
        }
    }

    /** Writes one line inside the host's lock, if its part has room. Never after the end line. */
    private boolean emit(Part part, String endpoint, String text, boolean fast) {
        if (!charge(part, esc(text) + endpoint.length() + LINE_OVERHEAD, fast)) {
            return false;
        }
        long at = wall.now();
        capture.read(at, endpoint, stepId, at - startedAt, null, text);
        return true;
    }

    private void writeCapLines() {
        List<String> lines;
        synchronized (stats) {
            lines = new ArrayList<>(capLines);
            capLines.clear();
        }
        for (String l : lines) {
            long at = wall.now();
            capture.read(at, CAP, stepId, at - startedAt, null, l);
        }
    }

    /** Takes what is pending (under {@code data}); null when nothing is due and {@code force} is off. */
    private Pending take(boolean force, long now) {
        synchronized (data) {
            boolean due = force || recs.size() >= FLUSH_RECORDS || snapPending.size() >= SNAP_CHUNK || now - lastFlushAt >= FLUSH_MS;
            if (!due) {
                return null;
            }
            lastFlushAt = now;
            Pending p = new Pending();
            for (int from = keysFlushed; from < keyList.size(); from += KEY_CHUNK) {
                int to = Math.min(keyList.size(), from + KEY_CHUNK);
                Json.Arr keys = Json.arr();
                for (int i = from; i < to; i++) {
                    keys.add(keyList.get(i));
                }
                p.keyChunks.add(Json.obj().put("from", from).put("keys", keys).toString());
                p.keyRanges.add(new int[] {from, to});
            }
            keysFlushed = keyList.size();
            for (Map.Entry<String, List<Object[]>> e : discPending.entrySet()) {
                for (Object[] row : e.getValue()) {
                    p.discRows.add(new Object[] {e.getKey(), row[0], row[1]});
                }
            }
            discPending.clear();
            p.snap.addAll(snapPending);
            snapPending.clear();
            p.recs.addAll(recs);
            recs.clear();
            for (int i = 0; i < speedPending.size(); i++) {
                p.speeds.add(speedPending.get(i));
                p.speedTexts.add(speedPendingText.get(i));
            }
            speedPending.clear();
            speedPendingText.clear();
            p.kmh = kmhText();
            return p;
        }
    }

    /** The pending data goes out through the host; false only when the step is over. */
    private boolean flush(boolean force) {
        final Pending p = take(force, mono.now());
        if (p == null) {
            return true;
        }
        return host.whileRunning(new Runnable() {
            @Override
            public void run() {
                write(p);
            }
        });
    }

    /** Inside the host's lock: keys first, then discovery, snapshot, the batch and the speed, so no record names a key not yet written. */
    private void write(Pending p) {
        for (int i = 0; i < p.keyChunks.size(); i++) {
            if (emit(Part.KEYS, KEYS, p.keyChunks.get(i), false)) {
                int[] r = p.keyRanges.get(i);
                keyWritten.set(r[0], r[1]);
            }
        }
        writeDiscovery(p);
        writeSnapshot(p);
        writeBatches(p);
        writeSpeeds(p);
        writeCapLines();
    }

    private void writeDiscovery(Pending p) {
        String kind = null;
        Json.Arr rows = null;
        int n = 0;
        for (Object[] row : p.discRows) {
            int k = (Integer) row[1];
            if (!keyWritten.get(k)) {
                synchronized (stats) {
                    discDropped++;
                }
                continue;
            }
            if (rows != null && (!row[0].equals(kind) || n >= DISC_CHUNK)) {
                writeDiscChunk(kind, rows);
                rows = null;
            }
            if (rows == null) {
                kind = (String) row[0];
                rows = Json.arr();
                n = 0;
            }
            rows.add(Json.arrOf(k, row[2]));
            n++;
        }
        if (rows != null) {
            writeDiscChunk(kind, rows);
        }
    }

    private void writeDiscChunk(String kind, Json.Arr rows) {
        if (!emit(Part.DISCOVERY, DISCOVERY, Json.obj().put("kind", kind).put("rows", rows).toString(), false)) {
            synchronized (stats) {
                discDropped += rows.size();
            }
        }
    }

    private void writeSnapshot(Pending p) {
        Json.Arr rows = Json.arr();
        int pending = 0;
        for (int i = 0; i <= p.snap.size(); i++) {
            boolean endOfList = i == p.snap.size();
            if (!endOfList) {
                Object[] s = p.snap.get(i);
                if (!keyWritten.get((Integer) s[0])) {
                    synchronized (stats) {
                        snapDroppedKey++;
                    }
                    continue;
                }
                rows.add(Json.arrOf(s[0], s[1]));
                pending++;
            }
            if (pending > 0 && (endOfList || pending >= SNAP_CHUNK)) {
                if (emit(Part.SNAPSHOT, SNAP, rows.toString(), false)) {
                    synchronized (stats) {
                        snapWritten += pending;
                    }
                } else {
                    synchronized (stats) {
                        snapDropped += pending;
                    }
                }
                rows = Json.arr();
                pending = 0;
            }
        }
    }

    private static String recText(long dt, Rec r) {
        StringBuilder rec = new StringBuilder();
        rec.append('[').append(dt).append(',').append(r.k).append(',');
        Json.quote(rec, r.raw);
        if (r.n > 0) {
            rec.append(',').append(r.n);
        }
        if (r.pushed) {
            rec.append(",\"p\"");
        }
        return rec.append(']').toString();
    }

    private void writeBatches(Pending p) {
        StringBuilder line = null;
        long t0 = 0;
        int inLine = 0;
        for (Rec r : p.recs) {
            if (!keyWritten.get(r.k)) {
                synchronized (stats) {
                    if (r.pushed) {
                        pushDroppedKey++;
                    } else {
                        chgDroppedKey++;
                    }
                }
                continue;
            }
            boolean startsLine = line == null;
            String rec = recText(startsLine ? 0 : r.at - t0, r);
            long cost = esc(rec) + 1 + (startsLine ? BATCH.length() + LINE_OVERHEAD : 0);
            if (!charge(r.pushed ? Part.PUSHED : Part.POLLED, cost, r.fast)) {
                synchronized (stats) {
                    if (r.pushed) {
                        pushDroppedBudget++;
                    } else {
                        chgDroppedBudget++;
                    }
                }
                continue;
            }
            if (startsLine) {
                t0 = r.at;
                line = new StringBuilder();
                line.append("{\"t0\":").append(t0).append(",\"kmh\":");
                Json.quote(line, p.kmh == null ? "" : p.kmh);
                line.append(",\"r\":[");
                inLine = 0;
            } else {
                line.append(',');
            }
            line.append(rec);
            inLine++;
            synchronized (stats) {
                if (r.pushed) {
                    pushWritten++;
                    win.pushWritten++;
                } else {
                    chgWritten++;
                }
            }
            if (inLine >= BATCH_RECORDS) {
                writeBatchLine(line);
                line = null;
            }
        }
        if (line != null) {
            writeBatchLine(line);
        }
    }

    private void writeBatchLine(StringBuilder line) {
        line.append("]}");
        long at = wall.now();
        capture.read(at, BATCH, stepId, at - startedAt, null, line.toString());
    }

    private void writeSpeeds(Pending p) {
        if (p.speeds.isEmpty()) {
            return;
        }
        long t0 = p.speeds.get(0)[0];
        Json.Arr s = Json.arr();
        for (int i = 0; i < p.speeds.size(); i++) {
            s.add(Json.arrOf(p.speeds.get(i)[0] - t0, p.speedTexts.get(i)));
        }
        emit(Part.RESERVE, SPEED, Json.obj().put("t0", t0).put("s", s).toString(), false);
    }

    /* ------------------------------------------------------------------ marks */

    /** "Sign seen" from a passenger: a time stamp and the speed at that moment; never ends the step. */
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
                emit(Part.MISC, MARK, Json.obj().put("label", text).put("kmh", kmh).put("kmhAt", kmhAt).toString(), false);
            }
        });
        return ok ? "Marked: " + label : "Not recorded: the step is over.";
    }

    /* ------------------------------------------------------------------ minutes and summaries */

    private void minuteEnded(long now) {
        int n = Math.min(sampleN, SAMPLE);
        long[] g = java.util.Arrays.copyOf(sample, n);
        java.util.Arrays.sort(g);
        long median = n == 0 ? 0 : g[n / 2];
        long p95 = n == 0 ? 0 : g[Math.min(n - 1, n * 95 / 100)];
        long max = n == 0 ? 0 : g[n - 1];
        int readsInMinute = sampleN;
        sampleN = 0;
        minuteNo++;
        boolean clean = discDoneAtMinuteStart;
        discDoneAtMinuteStart = discDone;
        boolean backoffNow = false;
        if (clean && firstMedianUs < 0) {
            firstMedianUs = median;
        } else if (clean && !backedOff && median > BACKOFF_FLOOR_US && median > 2 * firstMedianUs) {
            backedOff = true;
            backoffNow = true;
        }
        minuteEnd += MINUTE_MS;
        while (minuteEnd <= now) {
            minuteEnd += MINUTE_MS;
        }
        final String top = topKeys();
        final String line;
        final String backoffLine;
        synchronized (stats) {
            minutes++;
            line = Json.obj().put("minute", minuteNo).put("readsTimed", readsInMinute).put("medianUs", median).put("p95Us", p95)
                    .put("maxUs", max).put("firstMinuteMedianUs", firstMedianUs).put("baselineMinute", clean)
                    .put("idCount", plan.idCount()).put("rounds", rounds).put("lastRoundMs", lastRoundMs)
                    .put("dutyPercent", backedOff ? 30 : 60).put("queued", listen == null ? 0 : listen.queued())
                    .put("pushIn", pushIn).put("pushWritten", pushWritten).put("drainOnlyTicks", drainOnlyTicks)
                    .put("topPushKeys", top).toString();
            backoffLine = backoffNow ? Json.obj().put("minute", minuteNo).put("medianUs", median).put("firstMinuteMedianUs", firstMedianUs)
                    .put("text", "the car's own apps slowed the reads: the duty drops to 30 % for the rest of the drive").toString() : null;
        }
        host.whileRunning(new Runnable() {
            @Override
            public void run() {
                emit(Part.MISC, MINUTE, line, false);
                if (backoffLine != null) {
                    emit(Part.MISC, BACKOFF, backoffLine, false);
                }
            }
        });
    }

    /** The busiest pushed keys as "key=count", at most {@link #TOP_KEYS}. */
    private String topKeys() {
        List<Map.Entry<String, PushState>> all;
        synchronized (data) {
            all = new ArrayList<>(pushStates.entrySet());
        }
        Collections.sort(all, new Comparator<Map.Entry<String, PushState>>() {
            @Override
            public int compare(Map.Entry<String, PushState> a, Map.Entry<String, PushState> b) {
                return Long.compare(b.getValue().in, a.getValue().in);
            }
        });
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(TOP_KEYS, all.size()); i++) {
            sb.append(i == 0 ? "" : " ").append(all.get(i).getKey()).append('=').append(all.get(i).getValue().in);
        }
        return sb.toString();
    }

    private void summarise(long now) {
        final String line;
        synchronized (stats) {
            line = summaryLine();
            tot.add(win);
            win = new Counts();
            summaries++;
        }
        nextSummaryAt = now + SUMMARY_MS;
        host.whileRunning(new Runnable() {
            @Override
            public void run() {
                emit(Part.MISC, SUMMARY, line, false);
            }
        });
    }

    /** Call under {@code stats}. */
    private String summaryLine() {
        Counts c = win;
        Json.Obj o = Json.obj().put("reads", c.reads).put("supportAsks", c.supportAsks).put("zoneAsks", c.zoneAsks).put("changes", c.changes)
                .put("failures", c.failures).put("slow", c.slow).put("threw", c.threw).put("fastSlots", c.fastSlots).put("fastLate", c.fastLate)
                .put("busyMs", c.busyMs).put("pushIn", c.pushIn).put("pushWritten", c.pushWritten).put("rounds", rounds)
                .put("lastRoundMs", lastRoundMs).put("dutyPercent", backedOff ? 30 : 60).put("bytes", totalBytes);
        if (!Double.isNaN(lastKmh)) {
            o.put("lastKmh", kmhText());
        }
        return o.toString();
    }

    /**
     * The held pushes and everything pending, the last window's summary and the end line, once. The session calls it just before the end
     * marker, under its lock, so these are written directly; a callback from another thread only reaches the queue.
     */
    void writeEnd() {
        synchronized (stats) {
            if (ended) {
                return;
            }
        }
        heldDue(mono.now(), true);
        Pending p = take(true, mono.now());
        if (p != null) {
            write(p);
        }
        String windowLine;
        String text;
        long now = mono.now();
        synchronized (stats) {
            ended = true;
            windowLine = win.reads + win.fastSlots > 0 ? summaryLine() : null;
            tot.add(win);
            win = new Counts();
        }
        if (windowLine != null) {
            long at = wall.now();
            capture.read(at, SUMMARY, stepId, at - startedAt, null, windowLine);
        }
        text = endText(now);
        long at = wall.now();
        capture.read(at, END, stepId, at - startedAt, null, text);
    }

    private String endText(long now) {
        int heldPushes = 0;
        String top = topKeys();
        synchronized (data) {
            for (PushState st : pushStates.values()) {
                heldPushes += st.heldPushes;
            }
        }
        synchronized (stats) {
            Counts c = tot;
            Json.Obj o = Json.obj().put("reads", c.reads).put("supportAsks", c.supportAsks).put("zoneAsks", c.zoneAsks)
                    .put("failures", c.failures).put("slow", c.slow).put("threw", c.threw).put("fastSlots", c.fastSlots)
                    .put("fastLate", c.fastLate).put("fastSkipped", c.fastSkipped).put("busyMs", c.busyMs)
                    .put("elapsedMs", now - startMono).put("idCount", plan.idCount()).put("rounds", rounds).put("bulkTicks", bulkTicks)
                    .put("drainOnlyTicks", drainOnlyTicks).put("lastRoundMs", lastRoundMs).put("maxRoundMs", maxRoundMs)
                    .put("backedOff", backedOff).put("discoveryDone", discDone).put("zoneFallback", zoneFallback)
                    .put("zoneProbeAsks", zoneProbeAsks).put("zonesCapped", zonesCapped).put("discRows", discRows2)
                    .put("discDropped", discDropped)
                    .put("snapProduced", snapProduced).put("snapWritten", snapWritten).put("snapDropped", snapDropped)
                    .put("snapDroppedKey", snapDroppedKey)
                    .put("chgProduced", chgProduced).put("chgWritten", chgWritten).put("chgDroppedKeyCap", chgDroppedKeyCap)
                    .put("chgDroppedBudget", chgDroppedBudget).put("chgDroppedKey", chgDroppedKey)
                    .put("pushIn", pushIn).put("pushWritten", pushWritten).put("pushSame", pushSame).put("pushReplaced", pushReplaced)
                    .put("pushBlocked", pushBlocked).put("pushKeyCapNew", pushKeyCapNew).put("pushDroppedKeyCap", pushDroppedKeyCap)
                    .put("pushDroppedBudget", pushDroppedBudget).put("pushDroppedKey", pushDroppedKey).put("pushHeld", heldPushes)
                    .put("bytes", totalBytes).put("notes", notes).put("notesSuppressed", notesSuppressed).put("marks", marks)
                    .put("topPushKeys", top);
            Json.Obj budget = Json.obj();
            for (Part part : Part.values()) {
                budget.put(part.name().toLowerCase(Locale.US), used[part.ordinal()]);
            }
            o.put("used", budget);
            if (listen != null) {
                o.put("queueDropped", listen.queueDropped()).put("afterClose", listen.afterClose()).put("offered", listen.offered())
                        .put("unregistered", listen.unregisteredYet() ? listen.unregisterResult() : "pending");
            }
            return o.toString();
        }
    }
}
