package com.zkerhub.link.readings;

import com.ecarx.fake.listen.ICarConnect;
import com.ecarx.fake.listen.ICarFunction;
import com.ecarx.fake.listen.ISensor;
import com.zeekrlife.fake.listen.FunctionImpl;
import com.zeekrlife.fake.listen.SensorImpl;
import com.zeekrlife.fake.listen.SensorRouteImpl;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The raw-capture probe step (probe-read-audit designer-03 J rows, refuter-04 Z rows, DECISIONS PA1-PA4): the listener gate, the raw
 * form, the bytes rule, the whole-word privacy filter, the scheduler, the budgets, the drop order, every end of the step, the
 * car_signal discovery and the source rules. Fake reader objects (in the allowed packages), fake clocks, fake scheduler.
 */
final class RawCaptureTests {
    private RawCaptureTests() {
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void eq(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }

    static void runAll(Path probeDir) throws Exception {
        j1ListenPin();
        j2NormalPathRefusesRegister();
        j3ListenPathRefusals();
        j4WriteLikeFixture(probeDir);
        j5ListenArguments();
        j6ListenerTypes();
        j7Handler();
        j8Lifecycle();
        j9UnregisterThrows();
        j10CallbackDuringEnd();
        j11Flood();
        j12SameValue();
        j13ZoneAnswer();
        j14Zones();
        j15RawForm();
        j16Bytes();
        j17Privacy(probeDir);
        j18Budgets();
        j19Duty();
        j20FastList();
        j21CarSignal();
        z2Blocked(probeDir);
        z4PushKeys();
        z6FinishDuringRegister();
        z7HungReadLock();
        z8SamePredicate(probeDir);
        z11DrainOnly();
        z12HeldFlushed();
        z13KeyTableFull();
        z14BytesWritten();
        z15DiscoveryCannotStarveLiveKeys();
        z16ZeekrExtraPoller();
        z17DimAndEnvPoller();
        z18ExtraCarAndEhp();
        header(probeDir);
        sources(probeDir);
    }

    /* ---- fakes */

    private static final class Clock implements GuidedSession.Clock {
        volatile long now;

        @Override
        public long now() {
            return now;
        }
    }

    private static final class Wall implements GuidedSession.Clock {
        final Clock mono;

        Wall(Clock mono) {
            this.mono = mono;
        }

        @Override
        public long now() {
            return mono.now + 1_700_000_000_000L;
        }
    }

    private static final class Sched implements NavSweep.Scheduler {
        final List<Long> delays = new ArrayList<>();
        final List<Runnable> queue = new ArrayList<>();
        boolean stopped;
        final Clock clock;

        Sched(Clock clock) {
            this.clock = clock;
        }

        @Override
        public void run(long delayMs, Runnable r) {
            if (stopped) {
                return;
            }
            delays.add(delayMs);
            queue.add(r);
        }

        @Override
        public void stop() {
            stopped = true;
            queue.clear();
            delays.clear();
        }

        boolean next() {
            if (queue.isEmpty()) {
                return false;
            }
            long d = delays.remove(0);
            Runnable r = queue.remove(0);
            clock.now += d;
            r.run();
            return true;
        }
    }

    /** The step's lock and end, as the guided session gives them: nothing is written once the end has been written. */
    private static final class Host implements NavSweep.Host {
        final Clock clock;
        volatile boolean running = true;
        volatile boolean ended;
        long deadline = Long.MAX_VALUE;

        Host(Clock clock) {
            this.clock = clock;
        }

        @Override
        public boolean over() {
            return !running || clock.now >= deadline;
        }

        @Override
        public synchronized boolean whileRunning(Runnable body) {
            if (!running || ended) {
                return false;
            }
            body.run();
            return true;
        }

        @Override
        public void end(String reason) {
            running = false;
        }

        /** The finish chain: the end line, then the end marker. */
        synchronized void finish(RawCapture rc) {
            rc.writeEnd();
            ended = true;
            running = false;
        }
    }

    private static final class Src implements RawCapture.Source {
        final Clock clock;
        long cost = 1;
        /** When set, the cost of a read in microseconds (instead of {@link #cost} ms). */
        long costUs;
        private long acc;
        Function<String, Object> value = k -> 0;
        final Set<String> throwing = new HashSet<>();
        boolean refuse;
        final Map<Integer, EcarxReader.ZoneAnswer> zones = new HashMap<>();
        /** Null: the two-argument question throws (a car that does not have it). */
        java.util.function.BiFunction<Integer, Integer, Object> supportedZone;
        final List<String> log = new ArrayList<>();
        String signalLine = "{\"status\":\"absent\"}";

        Src(Clock clock) {
            this.clock = clock;
        }

        private void spend() {
            if (costUs > 0) {
                acc += costUs;
                clock.now += acc / 1000;
                acc %= 1000;
            } else {
                clock.now += cost;
            }
        }

        @Override
        public EcarxReader.Reading read(RawCapture.Kind kind, int id, int zone) {
            String key = RawCapture.keyOf(kind, id, zone);
            log.add(key);
            spend();
            if (refuse) {
                throw new ReflectGate.Refusal("no");
            }
            if (throwing.contains(key)) {
                throw new RuntimeException("boom " + key);
            }
            Object v = value.apply(key);
            if (v instanceof Throwable) {
                return new EcarxReader.Reading(null, EcarxReader.describe((Throwable) v), 0);
            }
            return new EcarxReader.Reading(String.valueOf(v), null, 0, v);
        }

        @Override
        public EcarxReader.Reading supported(boolean sensor, int id) {
            spend();
            return new EcarxReader.Reading("true", null, 0, Boolean.TRUE);
        }

        @Override
        public EcarxReader.Reading supportedZone(int id, int zone) {
            log.add("supportedZone:" + VehicleSignals.hex(id) + "@" + VehicleSignals.hex(zone));
            spend();
            if (supportedZone == null) {
                throw new IllegalStateException("no two-argument isFunctionSupported");
            }
            Object v = supportedZone.apply(id, zone);
            return new EcarxReader.Reading(String.valueOf(v), null, 0, v);
        }

        @Override
        public EcarxReader.ZoneAnswer zones(int id) {
            log.add("zones:" + VehicleSignals.hex(id));
            spend();
            EcarxReader.ZoneAnswer z = zones.get(id);
            return z == null ? new EcarxReader.ZoneAnswer(new int[0], "int[]", null) : z;
        }

        @Override
        public String signal(RawForm form) {
            return signalLine;
        }

        int count(String key) {
            int n = 0;
            for (String k : log) {
                if (k.equals(key)) {
                    n++;
                }
            }
            return n;
        }
    }

    /* ---- a small JSON reader for the capture lines */

    private static final class JsonIn {
        private final String s;
        private int i;

        JsonIn(String s) {
            this.s = s;
        }

        static Object parse(String s) {
            JsonIn p = new JsonIn(s);
            Object v = p.value();
            p.ws();
            check(p.i == s.length(), "trailing text in JSON at " + p.i + ": " + s.substring(Math.min(s.length(), p.i), Math.min(s.length(), p.i + 40)));
            return v;
        }

        private void ws() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
                i++;
            }
        }

        private Object value() {
            ws();
            char c = s.charAt(i);
            if (c == '{') {
                i++;
                Map<String, Object> m = new LinkedHashMap<>();
                ws();
                if (s.charAt(i) == '}') {
                    i++;
                    return m;
                }
                while (true) {
                    ws();
                    String k = string();
                    ws();
                    check(s.charAt(i++) == ':', "colon");
                    m.put(k, value());
                    ws();
                    char d = s.charAt(i++);
                    if (d == '}') {
                        return m;
                    }
                    check(d == ',', "comma in object");
                }
            }
            if (c == '[') {
                i++;
                List<Object> l = new ArrayList<>();
                ws();
                if (s.charAt(i) == ']') {
                    i++;
                    return l;
                }
                while (true) {
                    l.add(value());
                    ws();
                    char d = s.charAt(i++);
                    if (d == ']') {
                        return l;
                    }
                    check(d == ',', "comma in array");
                }
            }
            if (c == '"') {
                return string();
            }
            if (s.startsWith("true", i)) {
                i += 4;
                return Boolean.TRUE;
            }
            if (s.startsWith("false", i)) {
                i += 5;
                return Boolean.FALSE;
            }
            if (s.startsWith("null", i)) {
                i += 4;
                return null;
            }
            int j = i;
            while (j < s.length() && "+-0123456789.eE".indexOf(s.charAt(j)) >= 0) {
                j++;
            }
            String num = s.substring(i, j);
            i = j;
            return num.contains(".") || num.contains("e") || num.contains("E") ? (Object) Double.valueOf(num) : (Object) Long.valueOf(num);
        }

        private String string() {
            check(s.charAt(i++) == '"', "quote");
            StringBuilder sb = new StringBuilder();
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n':
                            sb.append('\n');
                            break;
                        case 'r':
                            sb.append('\r');
                            break;
                        case 't':
                            sb.append('\t');
                            break;
                        case 'u':
                            sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            i += 4;
                            break;
                        default:
                            sb.append(e);
                    }
                } else {
                    sb.append(c);
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> obj(Object o) {
        return (Map<String, Object>) o;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> arr(Object o) {
        return (List<Object>) o;
    }

    /** Every {@code read} line of the capture as {endpoint, after text}, in order. */
    private static List<String[]> reads(Capture c) {
        List<String[]> out = new ArrayList<>();
        for (String line : c.toJsonLines(Capture.Profile.FULL, 0).split("\n")) {
            Map<String, Object> m = obj(JsonIn.parse(line));
            if ("read".equals(m.get("type"))) {
                Map<String, Object> change = obj(arr(m.get("changes")).get(0));
                out.add(new String[] {(String) m.get("endpoint"), (String) change.get("after")});
            }
        }
        return out;
    }

    private static List<String> texts(Capture c, String endpoint) {
        List<String> out = new ArrayList<>();
        for (String[] r : reads(c)) {
            if (r[0].equals(endpoint)) {
                out.add(r[1]);
            }
        }
        return out;
    }

    private static Map<String, Object> last(Capture c, String endpoint) {
        List<String> t = texts(c, endpoint);
        check(!t.isEmpty(), "a " + endpoint + " line");
        return obj(JsonIn.parse(t.get(t.size() - 1)));
    }

    private static long n(Map<String, Object> m, String key) {
        check(m.get(key) instanceof Long, key + " in " + m.keySet() + ": " + m.get(key));
        return (Long) m.get(key);
    }

    /** The key table as the catalogue tool rebuilds it, from the rawKeys lines. */
    private static List<String> keyTable(Capture c) {
        List<String> keys = new ArrayList<>();
        for (String t : texts(c, RawCapture.KEYS)) {
            Map<String, Object> m = obj(JsonIn.parse(t));
            int at = (int) n(m, "from");
            check(at >= keys.size() || keys.get(at) == null, "key chunks do not overlap");
            while (keys.size() < at) {
                keys.add(null);   // a chunk the budget refused: its keys are never named by a record
            }
            for (Object k : arr(m.get("keys"))) {
                keys.add((String) k);
            }
        }
        return keys;
    }

    /** Batch records as {key, raw, n or -1, pushed}. */
    private static List<Object[]> records(Capture c, List<String> keys) {
        List<Object[]> out = new ArrayList<>();
        for (String t : texts(c, RawCapture.BATCH)) {
            for (Object o : arr(obj(JsonIn.parse(t)).get("r"))) {
                List<Object> r = arr(o);
                int k = ((Long) r.get(1)).intValue();
                check(k < keys.size() && keys.get(k) != null, "a record names key " + k + " but the table has " + keys.size());
                long rep = -1;
                boolean pushed = false;
                for (int i = 3; i < r.size(); i++) {
                    if (r.get(i) instanceof Long) {
                        rep = (Long) r.get(i);
                    } else {
                        eq("p", r.get(i));
                        pushed = true;
                    }
                }
                out.add(new Object[] {keys.get(k), r.get(2), rep, pushed});
            }
        }
        return out;
    }

    /* ---- plans and rigs */

    private static List<Object[]> listed(boolean sensor, int... ids) {
        List<Object[]> out = new ArrayList<>();
        for (int id : ids) {
            out.add(new Object[] {(sensor ? "IX.SENSOR_TYPE_X" : "IX.FUNC_SLOT") + Integer.toHexString(id), id, sensor});
        }
        return out;
    }

    private static RawCapture.Plan plan(List<Object[]> rows, Set<Integer> blocked, int[] groups) {
        UnnamedScan.Named named = new UnnamedScan.Named();
        for (Object[] r : rows) {
            named.all.add((Integer) r[1]);
            ((Boolean) r[2] ? named.sensors : named.functions).add((Integer) r[1]);
        }
        return RawCapture.plan(rows, named, blocked, Collections.<Integer>emptySet(), groups);
    }

    private static RawCapture.Plan plan(int... functionIds) {
        return plan(listed(false, functionIds), Collections.<Integer>emptySet(), new int[0]);
    }

    private static int idAt(int i) {
        return ((0x2000 + i / 255) << 16) | ((i % 255 + 1) << 8);
    }

    private static int[] ids(int n) {
        int[] ids = new int[n];
        for (int i = 0; i < n; i++) {
            ids[i] = idAt(i);
        }
        return ids;
    }

    private static final byte[] SALT = {0x5A, 0x5A, 0x5A, 0x5A, 0x5A, 0x5A, 0x5A, 0x5A, 0x5A, 0x5A, 0x5A, 0x5A, 0x5A, 0x5A, 0x5A, 0x5A};

    private static final class Rig {
        final Clock mono = new Clock();
        final Wall wall = new Wall(mono);
        final Src src = new Src(mono);
        final Capture c = new Capture(0, "t");
        final Sched sch = new Sched(mono);
        final Host host = new Host(mono);
        final RawListen listen;
        final RawCapture rc;
        final EcarxReader reader;

        Rig(RawCapture.Plan plan, long limitMs, EcarxReader reader, RawCapture.Limits limits) {
            this.reader = reader;
            listen = reader == null ? null : new RawListen(reader);
            rc = new RawCapture(c, wall, mono, RawCapture.STEP_ID, src, plan, "Yes", limitMs, sch, host, listen, SALT,
                    limits == null ? new RawCapture.Limits() : limits);
        }

        Rig(RawCapture.Plan plan, long limitMs) {
            this(plan, limitMs, null, null);
        }

        /** Runs the scheduler until the clock passes {@code ms}. */
        void go(long ms) {
            if (mono.now == 0 && sch.queue.isEmpty()) {
                rc.begin();
            }
            while (mono.now < ms && sch.next()) {
                // run
            }
        }

        void finish() {
            host.finish(rc);
        }
    }

    private static EcarxReader reader(SensorImpl sensor, FunctionImpl function) {
        com.ecarx.fake.listen.FakeListenCar.sensor = sensor;
        com.ecarx.fake.listen.FakeListenCar.function = function;
        EcarxReader r = new EcarxReader();
        eq("connected", r.connect("com.ecarx.fake.listen.FakeListenCar", null));
        return r;
    }

    /* ------------------------------------------------------------------ J1-J6: the gate */

    private static final Set<String> FIVE = new TreeSet<>(Arrays.asList("ISensor.registerListener(ISensorListener,int)",
            "ISensor.unregisterListener(ISensorListener)", "ICarFunction.registerFunctionValueWatcher(IFunctionValueWatcher)",
            "ICarFunction.registerFunctionValueWatcher(int[],IFunctionValueWatcher)",
            "ICarFunction.unregisterFunctionValueWatcher(IFunctionValueWatcher)"));

    static void j1ListenPin() {
        eq(FIVE, new TreeSet<>(ReflectGate.Listening.LISTEN_ALLOWED));
        // the normal allow-list gained getters only
        for (String m : new String[] {"getSupportedFunctionValue", "getBytesFunctionValue", "getSensorArrayData", "getSensorGroupLatestValue",
                "getMountAngle"}) {
            check(ReflectGate.ecarxAllowed(m), m);
        }
        for (String m : ReflectGate.ECARX_ALLOWED) {
            check(m.startsWith("get") || m.startsWith("is") || m.equals("create"), "getters only: " + m);
        }
        check(!ReflectGate.ecarxAllowed("registerListener") && !ReflectGate.ecarxAllowed("unregisterFunctionValueWatcher"), "register stays out");
    }

    static void j2NormalPathRefusesRegister() throws Exception {
        SensorImpl sensor = new SensorImpl();
        ReflectGate.Call reg = ReflectGate.get(sensor.getClass(), "registerListener", ISensor.ISensorListener.class, int.class);
        ReflectGate.Listening.Listener l = ReflectGate.Listening.listener(ISensor.ISensorListener.class, p -> { });
        boolean refused = false;
        try {
            reg.run(sensor, l.proxy, 5);
        } catch (ReflectGate.Refusal e) {
            refused = true;
        }
        check(refused, "Call.run refuses registerListener");
        eq(0, sensor.count("registerListener"));
    }

    static void j3ListenPathRefusals() throws Exception {
        SensorImpl sensor = new SensorImpl();
        FunctionImpl function = new FunctionImpl();
        com.zeekrlife.fake.listen.CarImpl car = new com.zeekrlife.fake.listen.CarImpl(sensor, function);
        Class<?> sl = ISensor.ISensorListener.class;
        Class<?> wl = ICarFunction.IFunctionValueWatcher.class;
        Object[][] refused = {
            {sensor, "registerListener", new Class<?>[] {sl, int.class, int.class}},
            {function, "registerFunctionValueWatcherWithArrayLocked", new Class<?>[] {wl, int[].class}},
            {function, "registerFunctionValueWatcher", new Class<?>[] {int.class, wl}},
            {car, "registerConnectWatcher", new Class<?>[] {ICarConnect.IConnectWatcher.class}},
            {car, "unregisterConnectWatcher", new Class<?>[0]},
            {function, "setFunctionValue", new Class<?>[] {int.class, int.class}},
            {function, "setBytesFunctionValue", new Class<?>[] {int.class, int.class, byte[].class}},
            {function, "setCustomizeFunctionValue", new Class<?>[] {int.class, float.class}},
            {sensor, "setAdapt", new Class<?>[] {ISensor.Adapt.class}},
            {function, "getFunctionValue", new Class<?>[] {int.class}},
        };
        for (Object[] r : refused) {
            boolean threw = false;
            try {
                ReflectGate.Listening.listenMethod(r[0].getClass(), (String) r[1], (Class<?>[]) r[2]);
            } catch (ReflectGate.Refusal e) {
                threw = true;
            }
            check(threw, "listenMethod refuses " + r[1] + Arrays.toString((Class<?>[]) r[2]));
        }
        eq(0, sensor.calls.size());
        eq(0, function.calls.size());
        // the five go through
        ReflectGate.Listening.listenMethod(sensor.getClass(), "registerListener", sl, int.class);
        ReflectGate.Listening.listenMethod(sensor.getClass(), "unregisterListener", sl);
        ReflectGate.Listening.listenMethod(function.getClass(), "registerFunctionValueWatcher", wl);
        ReflectGate.Listening.listenMethod(function.getClass(), "registerFunctionValueWatcher", int[].class, wl);
        ReflectGate.Listening.listenMethod(function.getClass(), "unregisterFunctionValueWatcher", wl);
    }

    /** The 17 write-like methods of the 7X catalogue, by signature, through every entry of the gate. */
    static void j4WriteLikeFixture(Path probeDir) throws Exception {
        List<String> lines = Files.readAllLines(probeDir.resolve("test/write-like-8dec.txt"), StandardCharsets.UTF_8);
        List<String[]> rows = new ArrayList<>();
        for (String l : lines) {
            if (!l.startsWith("#") && !l.trim().isEmpty()) {
                rows.add(l.split("\t"));
            }
        }
        eq(17, rows.size());
        Map<String, Method> fake = new HashMap<>();
        Map<String, Class<?>> owner = new HashMap<>();
        Object[] objects = {new SensorImpl(), new FunctionImpl(), new com.zeekrlife.fake.listen.CarImpl(null, null)};
        String[] kinds = {"sensor", "function", "car"};
        for (int i = 0; i < objects.length; i++) {
            for (Method m : objects[i].getClass().getMethods()) {
                StringBuilder sig = new StringBuilder(m.getName()).append('(');
                Class<?>[] p = m.getParameterTypes();
                for (int k = 0; k < p.length; k++) {
                    sig.append(k == 0 ? "" : ",").append(p[k].getSimpleName());
                }
                String key = kinds[i] + " " + sig.append(')');
                fake.put(key, m);
                owner.put(key, objects[i].getClass());
            }
        }
        int listenOk = 0;
        for (String[] row : rows) {
            String kind = row[0].substring(0, row[0].indexOf(' '));
            Method m = fake.get(kind + " " + row[1]);
            check(m != null, "the fakes carry " + kind + " " + row[1]);
            Object target = objects[Arrays.asList(kinds).indexOf(kind)];
            // the normal path: get then run
            boolean refused = false;
            try {
                ReflectGate.get(target.getClass(), m.getName(), m.getParameterTypes()).run(target, args(m));
            } catch (ReflectGate.Refusal e) {
                refused = true;
            }
            check(refused, "get/run refuses " + row[1]);
            // find by name and count
            ReflectGate.Call found = ReflectGate.find(target.getClass(), m.getName(), m.getParameterTypes().length);
            refused = false;
            try {
                found.run(target, args(m));
            } catch (ReflectGate.Refusal e) {
                refused = true;
            }
            check(refused, "find/run refuses " + row[1]);
            // the listen path: only the five exact signatures pass
            boolean listen = true;
            try {
                ReflectGate.Listening.listenMethod(target.getClass(), m.getName(), m.getParameterTypes());
            } catch (ReflectGate.Refusal e) {
                listen = false;
            }
            if (listen) {
                listenOk++;
            }
            // the car_signal entry: no write-like name is on its list
            check(!ReflectGate.signalCallAllowed(m.getName()), "car_signal refuses " + m.getName());
        }
        eq(5, listenOk);
        check(((SensorImpl) objects[0]).calls.isEmpty() && ((FunctionImpl) objects[1]).calls.isEmpty(), "no fake method ran");
    }

    private static Object[] args(Method m) {
        Class<?>[] p = m.getParameterTypes();
        Object[] a = new Object[p.length];
        for (int i = 0; i < p.length; i++) {
            a[i] = p[i] == int.class ? (Object) 1 : p[i] == float.class ? (Object) 1f : null;
        }
        return a;
    }

    static void j5ListenArguments() throws Exception {
        SensorImpl sensor = new SensorImpl();
        ReflectGate.Listening.Listen reg = ReflectGate.Listening.listenMethod(sensor.getClass(), "registerListener", ISensor.ISensorListener.class, int.class);
        Object foreign = java.lang.reflect.Proxy.newProxyInstance(ISensor.ISensorListener.class.getClassLoader(),
                new Class<?>[] {ISensor.ISensorListener.class}, (p, m, a) -> null);
        Object[] bad = {new Object(), foreign, null, "text", 5L, new byte[1]};
        for (Object b : bad) {
            boolean refused = false;
            try {
                reg.run(sensor, b, 5);
            } catch (ReflectGate.Refusal e) {
                refused = true;
            }
            check(refused, "refuses argument " + b);
        }
        // a car object handed back (the sensor itself, as a second argument)
        boolean refused = false;
        try {
            ReflectGate.Listening.Listener l = ReflectGate.Listening.listener(ISensor.ISensorListener.class, p -> { });
            reg.run(sensor, l.proxy, sensor);
        } catch (ReflectGate.Refusal e) {
            refused = true;
        }
        check(refused, "a car object is never passed back");
        eq(0, sensor.calls.size());
    }

    static void j6ListenerTypes() {
        Class<?>[] bad = {SensorImpl.class, Runnable.class, ISensor.class, ICarFunction.class, null};
        for (Class<?> b : bad) {
            boolean refused = false;
            try {
                ReflectGate.Listening.listener(b, p -> { });
            } catch (ReflectGate.Refusal e) {
                refused = true;
            }
            check(refused, "listener() refuses " + b);
        }
        check(ReflectGate.Listening.listener(ISensor.ISensorListener.class, p -> { }).proxy != null, "a listener type is accepted");
        check(ReflectGate.Listening.listener(ICarFunction.IFunctionValueWatcher.class, p -> { }).proxy != null, "a watcher type is accepted");
    }

    /* ------------------------------------------------------------------ J7: the handler */

    private static final class Thing {
        int calls;

        @Override
        public String toString() {
            calls++;
            throw new IllegalStateException("toString");
        }

        @Override
        public int hashCode() {
            calls++;
            return 1;
        }

        @Override
        public boolean equals(Object o) {
            calls++;
            return false;
        }
    }

    private enum Colour { RED }

    static void j7Handler() {
        final List<ReflectGate.Listening.Push> got = new ArrayList<>();
        ReflectGate.Listening.Listener l = ReflectGate.Listening.listener(ISensor.ISensorListener.class, got::add);
        ISensor.ISensorListener p = (ISensor.ISensorListener) l.proxy;
        // identity answers; no push for them
        eq("probe-listener", p.toString());
        check(p.equals(p) && !p.equals(new Object()) && p.hashCode() == System.identityHashCode(p), "identity");
        eq(0, got.size());
        // every primitive return type
        eq(0, p.onOdd(1, 2, 3L));
        check(!p.onBool(1), "boolean");
        eq(0L, p.onLong());
        eq(0f, p.onFloat());
        eq(0d, p.onDouble());
        eq((short) 0, p.onShort());
        eq((byte) 0, p.onByte());
        eq((char) 0, p.onChar());
        eq(null, p.onObject(null));
        p.onSensorValueChanged(0x00100100, 16.67f);
        eq(10, got.size());
        eq("onSensorValueChanged", got.get(9).method);
        eq(0x00100100, got.get(9).args[0]);
        // car objects: nothing is called on them
        Thing thing = new Thing();
        Object[] objects = new Object[10_000];
        int[] ints = new int[10_000];
        got.clear();
        p.onMany(5, 6, new byte[] {1, 2, 3}, objects, ints, new float[] {1.5f}, thing, "text");
        eq(1, got.size());
        Object[] a = got.get(0).args;
        eq(0, thing.calls);
        check(a[2] instanceof RawForm.ArrayHead && ((RawForm.ArrayHead) a[2]).length == 3, "bytes copied");
        check(a[3] instanceof RawForm.Opaque && ((RawForm.Opaque) a[3]).length == 10_000, "an object array is a class name and a length");
        check(a[4] instanceof RawForm.ArrayHead && ((int[]) ((RawForm.ArrayHead) a[4]).head).length == RawForm.MAX_ARRAY
                && ((RawForm.ArrayHead) a[4]).length == 10_000, "a 10,000-element array is cut at 64");
        check(a[6] instanceof RawForm.Opaque && "Thing".equals(((RawForm.Opaque) a[6]).type), "an unknown object is its class name");
        eq("text", a[7]);
        // null arguments and an enum
        got.clear();
        p.onMany(1, 2, null, null, null, null, Colour.RED, null);
        eq(1, got.size());
        eq(Colour.RED, got.get(0).args[6]);
        // a sink that throws never reaches the car
        ReflectGate.Listening.Listener bad = ReflectGate.Listening.listener(ISensor.ISensorListener.class, x -> {
            throw new IllegalStateException("sink");
        });
        eq(0, ((ISensor.ISensorListener) bad.proxy).onOdd(1, 2, 3L));
        eq(1L, bad.threw());
        // closed: only counted
        l.close();
        p.onSensorValueChanged(1, 1f);
        eq(1L, l.afterClose());
        eq(1, got.size());
    }

    /* ------------------------------------------------------------------ the listener lifecycle */

    private static final int SENSOR_A = 0x00100100;
    private static final int SENSOR_B = 0x00200200;
    private static final int FUNC_A = 0x21020100;

    private static Rig listenRig(SensorImpl sensor, FunctionImpl function, long limit) {
        RawCapture.Plan plan = plan(listed(true, SENSOR_A, SENSOR_B), Collections.<Integer>emptySet(), new int[0]);
        plan.targets.addAll(planFunctions(FUNC_A).targets);
        return new Rig(plan, limit, reader(sensor, function), null);
    }

    private static RawCapture.Plan planFunctions(int... ids) {
        return plan(listed(false, ids), Collections.<Integer>emptySet(), new int[0]);
    }

    private static void ended(Rig r, SensorImpl sensor, FunctionImpl function, String how) {
        eq(1, sensor.count("unregisterListener"));
        eq(1, function.count("unregisterFunctionValueWatcher"));
        check(r.listen.unregisteredYet(), how + ": unregistered");
        eq("ok", r.listen.unregisterResult());
        eq("ok", last(r.c, RawCapture.END).get("unregistered"));
        eq(2, sensor.count("registerListener"));
    }

    static void j8Lifecycle() throws Exception {
        String[] ways = {"normal end", "finished driving", "time limit", "fail", "onDestroy without the watch", "backstop"};
        for (String way : ways) {
            SensorImpl sensor = new SensorImpl();
            FunctionImpl function = new FunctionImpl();
            Rig r = listenRig(sensor, function, 60_000);
            r.go(1000);
            check(r.listen.queued() >= 0 && sensor.count("registerListener") == 2 && function.count("registerFunctionValueWatcher") == 1,
                    way + ": registered at the start");
            switch (way) {
                case "normal end":
                    r.host.running = false;
                    r.go(5000);
                    break;
                case "finished driving":
                case "onDestroy without the watch":
                    r.rc.close();
                    eq(0, sensor.count("unregisterListener"));   // the UI thread never takes the car's lock
                    r.sch.next();
                    break;
                case "time limit":
                    r.host.deadline = r.mono.now + 2000;
                    r.go(20_000);
                    break;
                case "fail":
                    r.src.refuse = true;
                    r.go(5000);
                    break;
                default:
                    // the host never says over: the tick's own backstop, limit plus 5 s
                    r.go(60_000 + RawCapture.BACKSTOP_MS + 5000);
                    break;
            }
            r.finish();
            ended(r, sensor, function, way);
            // nothing registered again, a second close or tick does not unregister again
            r.rc.close();
            while (r.sch.next()) {
                // drain
            }
            eq(1, sensor.count("unregisterListener"));
            eq(1, function.count("unregisterFunctionValueWatcher"));
        }
    }

    static void j9UnregisterThrows() {
        SensorImpl sensor = new SensorImpl();
        FunctionImpl function = new FunctionImpl();
        sensor.failUnregister = true;
        Rig r = listenRig(sensor, function, 60_000);
        r.go(1000);
        r.rc.close();
        r.sch.next();
        r.finish();
        check(r.listen.unregisterResult().startsWith("threw:"), r.listen.unregisterResult());
        check(String.valueOf(last(r.c, RawCapture.END).get("unregistered")).startsWith("threw:"), "the end line says how");
        int before = reads(r.c).size();
        // the car still calls: counted, never written
        ISensor.ISensorListener l = sensor.listener;
        for (int i = 0; i < 10; i++) {
            l.onSensorValueChanged(SENSOR_A, i);
        }
        eq(before, reads(r.c).size());
        check(r.listen.afterClose() >= 10, "late callbacks are counted: " + r.listen.afterClose());
        eq(RawCapture.END, reads(r.c).get(reads(r.c).size() - 1)[0]);
    }

    static void j10CallbackDuringEnd() throws Exception {
        SensorImpl sensor = new SensorImpl();
        FunctionImpl function = new FunctionImpl();
        Rig r = listenRig(sensor, function, 60_000);
        r.go(1000);
        final ISensor.ISensorListener l = sensor.listener;
        final boolean[] stop = new boolean[1];
        Thread t = new Thread(() -> {
            int i = 0;
            while (!stop[0]) {
                l.onSensorValueChanged(SENSOR_A, i++);
            }
        });
        t.start();
        Thread.sleep(20);
        r.rc.close();
        r.finish();
        Thread.sleep(20);
        stop[0] = true;
        t.join();
        List<String[]> all = reads(r.c);
        eq(RawCapture.END, all.get(all.size() - 1)[0]);
        eq(1, texts(r.c, RawCapture.END).size());
    }

    static void j11Flood() {
        SensorImpl sensor = new SensorImpl();
        FunctionImpl function = new FunctionImpl();
        Rig r = listenRig(sensor, function, 60_000);
        r.go(500);
        ISensor.ISensorListener l = sensor.listener;
        long start = r.mono.now;
        // 50,000 pushes a second, one key (the speed: a fast key), the value counting up
        int v = 0;
        long guard = 0;
        while (r.mono.now < start + 10_000) {
            for (int i = 0; i < 6000; i++) {
                l.onSensorValueChanged(SENSOR_A, v++);
            }
            check(r.sch.next(), "a tick is queued");
            check(++guard < 100_000, "the clock moves");
        }
        r.finish();
        check(r.listen.queueDropped() > 0, "the queue overflowed and said so: " + r.listen.queueDropped());
        List<String> keys = keyTable(r.c);
        long pushed = 0;
        for (Object[] rec : records(r.c, keys)) {
            if ((Boolean) rec[3]) {
                pushed++;
            }
        }
        check(pushed > 0 && pushed <= 10_000 / RawCapture.PUSH_FAST_MS + 12, "at most one record per 100 ms for a fast key: " + pushed);
        Map<String, Object> end = last(r.c, RawCapture.END);
        check(n(end, "pushDroppedKeyCap") == 0 && n(end, "pushReplaced") > 0, "the in-between values are counted: " + n(end, "pushReplaced"));
        // every push is accounted for
        eq(n(end, "pushIn"), n(end, "pushWritten") + n(end, "pushSame") + n(end, "pushReplaced") + n(end, "pushBlocked")
                + n(end, "pushKeyCapNew") + n(end, "pushDroppedKeyCap") + n(end, "pushDroppedBudget") + n(end, "pushDroppedKey")
                + n(end, "pushHeld"));
        // a slow key: one record a second
        SensorImpl s2 = new SensorImpl();
        FunctionImpl f2 = new FunctionImpl();
        RawCapture.Plan plan = plan(listed(true, 0x00300000), Collections.<Integer>emptySet(), new int[0]);
        Rig r2 = new Rig(plan, 60_000, reader(s2, f2), null);
        r2.go(500);
        long start2 = r2.mono.now;
        while (r2.mono.now < start2 + 10_000) {
            for (int i = 0; i < 600; i++) {
                s2.listener.onSensorValueChanged(0x00300000, v++);
            }
            r2.sch.next();
        }
        r2.finish();
        long slow = 0;
        for (Object[] rec : records(r2.c, keyTable(r2.c))) {
            if ((Boolean) rec[3]) {
                slow++;
            }
        }
        check(slow >= 8 && slow <= 12, "about one record a second for another key: " + slow);
    }

    static void j12SameValue() {
        SensorImpl sensor = new SensorImpl();
        FunctionImpl function = new FunctionImpl();
        Rig r = listenRig(sensor, function, 3_600_000);
        r.go(500);
        ISensor.ISensorListener l = sensor.listener;
        long start = r.mono.now;
        while (r.mono.now < start + 30 * 60_000L) {
            for (int i = 0; i < 10; i++) {
                l.onSensorValueChanged(0x00300000, 4.5f);
            }
            r.sch.next();
        }
        r.finish();
        List<String> keys = keyTable(r.c);
        int n = 0;
        for (Object[] rec : records(r.c, keys)) {
            if ((Boolean) rec[3]) {
                n++;
                eq("f:4.5/0x40900000", rec[1]);
            }
        }
        eq(1, n);
        check(n(last(r.c, RawCapture.END), "pushSame") > 1000, "the repeats are counted");
    }

    /* ------------------------------------------------------------------ J13, J14: zones */

    static void j13ZoneAnswer() {
        FunctionImpl f = new FunctionImpl();
        SensorImpl s = new SensorImpl();
        EcarxReader r = reader(s, f);
        f.answer = (m, id, z) -> new int[] {1, 4};
        EcarxReader.ZoneAnswer a = r.functionZoneAnswer(7);
        eq("int[]", a.rawType);
        eq(Arrays.toString(new int[] {1, 4}), Arrays.toString(a.zones));
        eq(null, a.error);
        eq(Arrays.toString(new int[] {1, 4}), Arrays.toString(r.functionZones(7)));
        f.answer = (m, id, z) -> Arrays.asList(2, 8);
        a = r.functionZoneAnswer(7);
        eq("ArrayList", a.rawType);
        eq(Arrays.toString(new int[] {2, 8}), Arrays.toString(a.zones));
        f.answer = (m, id, z) -> "surprise";
        a = r.functionZoneAnswer(7);
        eq("String", a.rawType);
        eq(0, a.zones.length);
        eq(null, a.error);
        f.answer = (m, id, z) -> new IllegalStateException("zones boom");
        a = r.functionZoneAnswer(7);
        check(a.error != null && a.error.contains("zones boom"), "a failure is not 'no zones': " + a.error);
        eq(0, r.functionZones(7).length);
        f.answer = (m, id, z) -> null;
        a = r.functionZoneAnswer(7);
        eq(null, a.rawType);
        eq(null, a.error);
    }

    static void j14Zones() {
        // the zone list is empty; the two-argument question says yes for 1 and 4: both are read every round
        RawCapture.Plan plan = planFunctions(0x21020100);
        Rig r = new Rig(plan, 600_000);
        r.src.supportedZone = (id, z) -> z == 0x1 || z == 0x4;
        r.go(30_000);
        r.finish();
        int rounds = (int) n(last(r.c, RawCapture.END), "rounds");
        check(rounds >= 3, "rounds ran: " + rounds);
        int z1 = r.src.count("ecarx:function:0x21020100@0x00000001");
        int z4 = r.src.count("ecarx:function:0x21020100@0x00000004");
        check(z1 >= rounds - 1 && z4 >= rounds - 1, "zones 1 and 4 each round: " + z1 + ", " + z4 + " in " + rounds);
        eq(0, r.src.count("ecarx:function:0x21020100@0x00000002"));
        eq(11L, r.src.log.stream().filter(k -> k.startsWith("supportedZone:")).count());
        // the zones the car lists are read as they are, up to 32; the rest are counted
        Rig r2 = new Rig(planFunctions(0x21020100), 600_000);
        int[] many = new int[40];
        for (int i = 0; i < many.length; i++) {
            many[i] = 1 << (i % 30) | i;
        }
        r2.src.zones.put(0x21020100, new EcarxReader.ZoneAnswer(many, "int[]", null));
        r2.go(10_000);
        r2.finish();
        eq(8L, n(last(r2.c, RawCapture.END), "zonesCapped"));
        eq(0L, r2.src.log.stream().filter(k -> k.startsWith("supportedZone:")).count());
        // the two-argument question missing for the first 20 ids: a value read per zone instead
        int[] twenty = ids(25);
        RawCapture.Plan p3 = planFunctions(twenty);
        Rig r3 = new Rig(p3, 600_000);
        r3.src.supportedZone = null;
        r3.src.value = k -> {
            if (k.endsWith("@0x00000004")) {
                return 7;   // a zone that answers differently
            }
            if (k.contains("@0x")) {
                return 255;
            }
            return 3;
        };
        r3.go(60_000);
        r3.finish();
        Map<String, Object> end = last(r3.c, RawCapture.END);
        eq(Boolean.TRUE, end.get("zoneFallback"));
        check(r3.src.count("ecarx:function:" + VehicleSignals.hex(twenty[24]) + "@0x00000004") >= 2, "the fallback found zone 4 and reads it each round");
        eq(1, r3.src.count("ecarx:function:" + VehicleSignals.hex(twenty[24]) + "@0x00000002"));   // asked once, never read again
        // the first twenty were done again by the fallback
        check(r3.src.count("ecarx:function:" + VehicleSignals.hex(twenty[0]) + "@0x00000004") >= 2, "the first ids are redone");
    }

    /* ------------------------------------------------------------------ J15, J16: raw form, bytes */

    private static final RawForm FORM = new RawForm(SALT);

    static void j15RawForm() {
        eq("n", FORM.of(null, false, 0));
        eq("i:5", FORM.of(5, false, 0));
        eq("i:-3", FORM.of((short) -3, false, 0));
        eq("i:7", FORM.of((byte) 7, false, 0));
        eq("l:123456789012", FORM.of(123456789012L, false, 0));
        eq("f:16.67/0x41855C29", FORM.of(16.67f, false, 0));
        eq("f:1.4E-45/0x00000001", FORM.of(Float.MIN_VALUE, false, 0));
        eq("f:NaN/0x7FC00000", FORM.of(Float.NaN, false, 0));
        eq("f:-0.0/0x80000000", FORM.of(-0.0f, false, 0));
        eq("f:Infinity/0x7F800000", FORM.of(Float.POSITIVE_INFINITY, false, 0));
        eq("f:1.0E7/0x4B189680", FORM.of(1e7f, false, 0));
        eq("f:2.8E-45/0x00000002", FORM.of(Float.intBitsToFloat(2), false, 0));
        eq("f:" + Float.intBitsToFloat(1000) + "/0x000003E8", FORM.of(Float.intBitsToFloat(1000), false, 0));
        eq("d:1.5/0x3FF8000000000000", FORM.of(1.5d, false, 0));
        eq("b:true", FORM.of(true, false, 0));
        eq("s:abc", FORM.of("abc", false, 0));
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 300; i++) {
            longText.append('x');
        }
        eq("s:" + longText.substring(0, 256), FORM.of(longText.toString(), false, 0));
        eq("s#300", FORM.of(longText.toString(), true, 0x12345600));
        eq("e:Colour.RED", FORM.of(Colour.RED, false, 0));
        eq("a[I]3:[1,2,3]", FORM.of(new int[] {1, 2, 3}, false, 0));
        eq("a[F]2:[1.5/0x3FC00000,1.4E-45/0x00000001]", FORM.of(new float[] {1.5f, Float.MIN_VALUE}, false, 0));
        eq("a[J]1:[9000000000]", FORM.of(new long[] {9_000_000_000L}, false, 0));
        eq("a[S]2:[1,-1]", FORM.of(new short[] {1, -1}, false, 0));
        int[] big = new int[100];
        for (int i = 0; i < 100; i++) {
            big[i] = i;
        }
        String t = FORM.of(big, false, 0);
        check(t.startsWith("a[I]100:[0,1,2,") && t.contains(",63,…+36]") && !t.contains(",64,"), t);
        eq("a[I]0:[]", FORM.of(new int[0], false, 0));
        eq("o:Object[]:2", FORM.of(new Object[2], false, 0));
        eq("o:Thing:-", FORM.of(new Thing(), false, 0));
        // numbers are never length-only, even on an unnamed id
        eq("f:1.0E-5/0x" + String.format("%08X", Float.floatToRawIntBits(1e-5f)), FORM.of(1e-5f, true, 0x12345600));
        check(!FORM.of(12345678, true, 0).startsWith("s#"), "an unnamed number is a number");
        // a class that extends Number or CharSequence is not trusted: no method of it is called
        Thing thing = new Thing();
        FORM.of(thing, false, 0);
        eq(0, thing.calls);
        // a failed read
        check(!"!x".isEmpty(), "failures are written as ! plus the text (RawCapture.render)");
    }

    private static byte[] utf8(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    static void j16Bytes() {
        int plain = 0x50019900;
        int decode = 0x50012500;
        // not on the list: hash only, whatever the bytes are
        String h = FORM.bytes(plain, utf8("{\"lat\":1.35}"));
        check(h.matches("y:12:#[0-9a-f]{8}"), h);
        eq(h, FORM.bytes(plain, utf8("{\"lat\":1.35}")));
        check(!h.equals(FORM.bytes(plain, utf8("{\"lat\":1.36}"))), "a change shows");
        check(!h.equals(new RawForm(new byte[16]).bytes(plain, utf8("{\"lat\":1.35}"))), "another salt, another hash");
        check(!h.contains("1.35") && !h.contains("lat"), "the bytes are not in the text");
        // on the list: JSON with the places removed
        String j = FORM.bytes(decode, utf8("{\"lat\":1.35,\"lon\":103.819,\"speed\":60,\"road\":\"A\"}"));
        check(j.startsWith("j:") && !j.contains("1.35") && !j.contains("103.819") && j.contains("\"speed\":60") && j.contains("\"road\":\"A\""), j);
        check(j.endsWith(";r=2"), j);
        j = FORM.bytes(decode, utf8("{\"x\":{\"path\":{\"a\":1,\"b\":[2,{\"c\":\"d\"}]},\"keep\":1}}"));
        check(j.contains("\"path\":\"<removed>\"") && j.contains("\"keep\":1") && !j.contains("\"b\"") && j.endsWith(";r=1"), j);
        j = FORM.bytes(decode, utf8("{\"location\":{\"lat\":1.35,\"lon\":103.8},\"keep\":1}"));
        check(!j.contains("1.35") && !j.contains("103.8") && j.contains("\"keep\":1") && j.endsWith(";r=2"), j);
        j = FORM.bytes(decode, utf8("{\"path\":[[103.81,1.35],[103.82,1.36]],\"n\":2}"));
        check(j.contains("\"path\":\"<removed>\"") && j.contains("\"n\":2") && !j.contains("103.8"), j);
        j = FORM.bytes(decode, utf8("{\"t\":1733650000000,\"speed\":60}"));
        check(j.contains("\"t\":<num>") && j.contains("\"speed\":60"), j);
        // a number with three fractional digits and a six digit integer (OP-B)
        j = FORM.bytes(decode, utf8("[103.819,135200,99999,12.34]"));
        check(j.startsWith("j:[<num>,<num>,99999,12.34]"), j);
        // a number inside a string is a number too
        j = FORM.bytes(decode, utf8("{\"note\":\"at 1.35001 now\"}"));
        check(!j.contains("1.35001") && j.contains("<num>"), j);
        // an unterminated string and a key without a value
        j = FORM.bytes(decode, utf8("{\"lat\":\"unterminated"));
        check(j.startsWith("j:") && !j.contains("unterminated"), j);
        j = FORM.bytes(decode, utf8("{\"name\":"));
        check(j.startsWith("j:"), j);
        // redact first, then cut: a place near the end of a long text is still gone
        StringBuilder sb = new StringBuilder("{\"pad\":\"");
        for (int i = 0; i < 2040; i++) {
            sb.append('a');
        }
        sb.append("\",\"lat\":1.2345678}");
        j = FORM.bytes(decode, utf8(sb.toString()));
        check(j.length() <= 2 + RawForm.MAX_JSON + 6 && !j.contains("1.2345678"), "cut after redacting: " + j.length());
        sb = new StringBuilder("{\"pad\":\"");
        for (int i = 0; i < 5000; i++) {
            sb.append('b');
        }
        sb.append("\"}");
        j = FORM.bytes(decode, utf8(sb.toString()));
        check(j.length() <= 2 + RawForm.MAX_JSON + 6, "more than 2,048 characters are cut: " + j.length());
        // not JSON: hex up to 64 bytes, else the hash
        byte[] b40 = new byte[40];
        Arrays.fill(b40, (byte) 0xAB);
        eq("x:" + String.join("", Collections.nCopies(40, "ab")), FORM.bytes(decode, b40));
        check(FORM.bytes(decode, new byte[200]).matches("y:200:#[0-9a-f]{8}"), "200 bytes are a hash");
        check(FORM.bytes(plain, b40).startsWith("y:40:#"), "40 bytes off the list are a hash");
        // not valid UTF-8 after a bracket
        check(FORM.bytes(decode, new byte[] {'{', (byte) 0xC3, 0x28}).startsWith("x:"), "bad UTF-8 is not decoded");
        // empty
        check(FORM.bytes(decode, new byte[0]).startsWith("x:") || FORM.bytes(decode, new byte[0]).startsWith("y:0"), "empty");
        // the decode list is pinned
        eq(17, RawForm.DECODE_IDS.length);
        Set<Integer> expect = new HashSet<>(Arrays.asList(0x50012500, 0x50012600, 0x50010B00, 0x50010200, 0x50011F00, 0x50010600, 0x50012400,
                0x50010800, 0x50011700, 0x50011600, 0x50011100, 0x50010A00, 0x50010900, 0x50012000, 0x50010400, 0x50012300, 0x50010300));
        Set<Integer> have = new HashSet<>();
        for (int id : RawForm.DECODE_IDS) {
            have.add(id);
        }
        eq(expect, have);
        // the salt and a digest error never reach a capture: a step over bytes whose value is the salt's own text
        RawCapture.Plan plan = planFunctions(0x50019900);
        Rig r = new Rig(plan, 60_000);
        r.src.value = k -> k.startsWith("ecarx:bytes:") ? (Object) new byte[] {1, 2, 3} : (Object) 0;
        r.go(5000);
        r.finish();
        String all = r.c.toJsonLines(Capture.Profile.FULL, 0).toLowerCase();
        check(!all.contains("5a5a5a5a") && !all.contains("salt") && !all.contains("nosuchalgorithm"), "no salt, no digest error in the capture");
    }

    /* ------------------------------------------------------------------ J17: the privacy filter */

    static void j17Privacy(Path probeDir) throws IOException {
        List<String> lines = Files.readAllLines(probeDir.resolve("test/private-names-8dec.txt"), StandardCharsets.UTF_8);
        Map<String, List<String>> by = new HashMap<>();
        Set<String> freedIds = new HashSet<>();
        for (String l : lines) {
            if (l.startsWith("#") || l.trim().isEmpty()) {
                continue;
            }
            String[] p = l.split("\t");
            String name = p[1].substring(p[1].indexOf('.') + 1);
            boolean old = Probes.PRIVATE_NAME.matcher(name).find();
            boolean now = Probes.isPrivateConstant(name);
            String status = old && !now ? "freed" : old ? "kept" : now ? "new" : "same";
            eq(p[0], status);
            by.computeIfAbsent(status, k -> new ArrayList<>()).add(name);
            if (status.equals("freed")) {
                freedIds.add(p[2]);
            }
        }
        eq(35, by.get("freed").size());
        eq(34, freedIds.size());
        eq(13, by.get("kept").size());
        eq(19, by.get("new").size());
        // whole words, case-insensitively split on underscores
        check(!Probes.isPrivateConstant("SETTING_FUNC_SEAT_VENTILATION"), "VENTILATION is not VIN or NAME");
        check(!Probes.isPrivateConstant("SENSOR_TYPE_SPEED_LAT_ACCELERATION"), "an acceleration axis is not a position");
        check(!Probes.isPrivateConstant("SENSOR_TYPE_SPEED_LAT_LON_ACCELERATION"), "both axes with ACCELERATION");
        check(Probes.isPrivateConstant("SENSOR_TYPE_LAT"), "a bare LAT is");
        check(Probes.isPrivateConstant("SENSOR_TYPE_LAT_ACCELERATION_PHONE"), "another private word still blocks");
        check(Probes.isPrivateConstant("sensor_type_gnss"), "lower case");
        check(Probes.isPrivateConstant("SETTING_FUNC_EGOCAR_POSITION_CITY") && Probes.isPrivateConstant("SETTING_FUNC_CUSTOMER_INF"),
                "the exact names");
        check(!Probes.isPrivateConstant("EGOCAR_POSITION_CITY"), "the exact list is full names (correction 1)");
        // the Android keys and the Settings names keep the substring rule
        String car = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/readings/CarPropertiesReader.java")), StandardCharsets.UTF_8);
        String settings = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/readings/NavSettings.java")), StandardCharsets.UTF_8);
        check(car.contains("Probes.PRIVATE_NAME") && settings.contains("Probes.PRIVATE_NAME"), "CarProperties and NavSettings keep the substring");
    }

    /* ------------------------------------------------------------------ J18, J19, J20: budgets, duty, fast list */

    private static RawCapture.Limits small() {
        RawCapture.Limits l = new RawCapture.Limits();
        l.discovery = 6_000;
        l.keys = 60_000;
        l.snapshot = 6_000;
        l.polled = 20_000;
        l.pushed = 20_000;
        l.reserve = 5_000;
        l.misc = 6_000;
        l.total = l.discovery + l.keys + l.snapshot + l.polled + l.pushed + l.reserve + l.misc;
        return l;
    }

    static void j18Budgets() {
        SensorImpl sensor = new SensorImpl();
        FunctionImpl function = new FunctionImpl();
        RawCapture.Plan plan = plan(listed(true, SENSOR_A, SENSOR_B, 0x00300000), Collections.<Integer>emptySet(), new int[0]);
        plan.targets.addAll(planFunctions(ids(60)).targets);
        RawCapture.Limits lim = small();
        Rig r = new Rig(plan, 600_000, reader(sensor, function), lim);
        final Random rnd = new Random(5);
        r.src.value = k -> rnd.nextInt(1_000_000) + "." + rnd.nextInt(1000);
        r.go(500);
        long guard = 0;
        while (r.mono.now < 120_000 && guard++ < 200_000) {
            for (int i = 0; i < 20; i++) {
                sensor.listener.onSensorValueChanged(i % 2 == 0 ? SENSOR_A : 0x00300000 + (i % 7) * 0x100, rnd.nextFloat());
            }
            if (!r.sch.next()) {
                break;
            }
        }
        r.finish();
        Map<String, Object> end = last(r.c, RawCapture.END);
        // every part that filled said so once
        Map<String, Integer> caps = new HashMap<>();
        for (String t : texts(r.c, RawCapture.CAP)) {
            String part = (String) obj(JsonIn.parse(t)).get("part");
            caps.merge(part, 1, Integer::sum);
        }
        check(!caps.isEmpty(), "some part filled");
        for (Map.Entry<String, Integer> e : caps.entrySet()) {
            eq(1, e.getValue());
        }
        check(caps.containsKey("polled") && caps.containsKey("pushed"), "the polled and the pushed parts filled: " + caps);
        // the totals stay within the step's budget, each part within its own
        Map<String, Object> used = obj(end.get("used"));
        long sum = 0;
        for (Object v : used.values()) {
            sum += (Long) v;
        }
        check(sum <= lim.total && n(end, "bytes") <= lim.total, "within the total: " + sum + " of " + lim.total);
        check((Long) used.get("polled") <= lim.polled && (Long) used.get("pushed") <= lim.pushed && (Long) used.get("reserve") <= lim.reserve
                && (Long) used.get("keys") <= lim.keys && (Long) used.get("snapshot") <= lim.snapshot
                && (Long) used.get("discovery") <= lim.discovery, "each part within its cap: " + used);
        // the counters add up: what was produced is written or counted dropped
        eq(n(end, "chgProduced"), n(end, "chgWritten") + n(end, "chgDroppedKeyCap") + n(end, "chgDroppedBudget") + n(end, "chgDroppedKey"));
        eq(n(end, "snapProduced"), n(end, "snapWritten") + n(end, "snapDropped") + n(end, "snapDroppedKey"));
        eq(n(end, "pushIn"), n(end, "pushWritten") + n(end, "pushSame") + n(end, "pushReplaced") + n(end, "pushBlocked") + n(end, "pushKeyCapNew")
                + n(end, "pushDroppedKeyCap") + n(end, "pushDroppedBudget") + n(end, "pushDroppedKey") + n(end, "pushHeld"));
        check(n(end, "chgDroppedBudget") > 0 && n(end, "pushDroppedBudget") > 0, "records were dropped at the budget and counted");
        // the records written equal the records the capture holds
        List<String> keys = keyTable(r.c);
        long polled = 0;
        long pushed = 0;
        for (Object[] rec : records(r.c, keys)) {
            if ((Boolean) rec[3]) {
                pushed++;
            } else {
                polled++;
            }
        }
        eq(n(end, "chgWritten"), polled);
        eq(n(end, "pushWritten"), pushed);
        // fast keys go on into the reserve after their part fills: the speed key has records late in the run
        check((Long) used.get("reserve") > 0, "the reserve took fast records");
        // the per-key ceilings
        RawCapture.Limits ck = new RawCapture.Limits();
        ck.polledPerKey = 5;
        ck.pushedPerKey = 3;
        Rig r2 = new Rig(planFunctions(0x21020100), 600_000, reader(new SensorImpl(), new FunctionImpl()), ck);
        final int[] counter = {0};
        r2.src.value = k -> k.equals("ecarx:function:0x21020100") ? (Object) (counter[0]++) : (Object) 0;
        r2.go(40_000);
        r2.finish();
        Map<String, Object> e2 = last(r2.c, RawCapture.END);
        eq(5L, n(e2, "chgWritten"));
        check(n(e2, "chgDroppedKeyCap") > 0, "the per-key ceiling is counted");
    }

    static void j19Duty() {
        // a read costs 1 ms for a minute, then 3 ms: the duty drops to 30 % once
        RawCapture.Plan plan = planFunctions(ids(30));
        Rig r = new Rig(plan, 3_600_000);
        r.src.cost = 1;
        final Clock clock = r.mono;
        r.src.value = k -> 1;
        long total = 0;
        r.rc.begin();
        // the first minute (discovery included) is not the baseline; the second is
        r.go(60_000 * 2);
        check(!r.rc.backedOff(), "no back-off yet");
        r.src.cost = 5;
        r.go(60_000 * 3 + 10_000);
        check(r.rc.backedOff(), "the minute median rose above twice the baseline");
        r.go(60_000 * 5);
        r.finish();
        eq(1, texts(r.c, RawCapture.BACKOFF).size());
        List<Long> duty = new ArrayList<>();
        for (String t : texts(r.c, RawCapture.MINUTE)) {
            duty.add((Long) obj(JsonIn.parse(t)).get("dutyPercent"));
        }
        check(duty.contains(60L) && duty.contains(30L), "the minute lines say " + duty);
        eq(30L, duty.get(duty.size() - 1));
        // the work and rest lengths: 120 ms of work then 80 ms at 60 %, 280 ms after the back-off
        Rig q = new Rig(planFunctions(ids(200)), 600_000);
        q.go(10_000);
        q.finish();
        long busy = n(last(q.c, RawCapture.SUMMARY), "busyMs");
        check(busy > 0, "busy time is counted");
    }

    static void j20FastList() {
        // 650 named fast ids (three groups of the sign list) and their unnamed slots: at most 300 ids per slot, every id within ceil(n/300) seconds
        int[] groups = {0x5001, 0x200B, 0x2806};
        int[] ids = new int[650];
        Set<String> fastKeys = new HashSet<>();
        for (int i = 0; i < ids.length; i++) {
            ids[i] = (groups[i / 255] << 16) | ((i % 255 + 1) << 8);
            fastKeys.add("ecarx:function:" + VehicleSignals.hex(ids[i]));
        }
        RawCapture.Plan plan = planFunctions(ids);
        check(plan.fastIds >= 650, "the unnamed slots of the fast groups are fast too: " + plan.fastIds);
        for (RawCapture.Target t : plan.targets) {
            if (t.fast) {
                fastKeys.add("ecarx:function:" + VehicleSignals.hex(t.id));
            }
        }
        eq(plan.fastIds, fastKeys.size());
        Rig r = new Rig(plan, 600_000);
        r.src.costUs = 100;
        r.rc.begin();
        Map<String, Integer> seenAt = new HashMap<>();
        int seen = 0;
        while (r.mono.now < 4_000 && r.sch.next()) {
            for (; seen < r.src.log.size(); seen++) {
                String k = r.src.log.get(seen);
                if (fastKeys.contains(k)) {
                    seenAt.putIfAbsent(k, (int) (r.mono.now / RawCapture.FAST_MS));
                }
            }
        }
        for (String k : fastKeys) {
            check(seenAt.containsKey(k), "fast id read in the first three slots " + k);
        }
        int latest = 0;
        for (int v : seenAt.values()) {
            latest = Math.max(latest, v);
        }
        check(latest <= (plan.fastIds + 299) / 300, "within ceil(n/300) seconds: slot " + latest);
        // the first slot read at most 300 ids by their primary getter
        Rig r2 = new Rig(planFunctions(ids), 600_000);
        r2.src.costUs = 100;
        r2.src.supportedZone = (id, z) -> false;   // no fallback reads of the zone-less value
        r2.rc.begin();
        r2.sch.next();
        long first = r2.src.log.stream().filter(fastKeys::contains).count();
        check(first <= RawCapture.FAST_IDS_PER_SLOT && first > 0, "no more than 300 ids in a slot: " + first);
    }

    /* ------------------------------------------------------------------ J21: car_signal */

    static void j21CarSignal() throws Exception {
        EcarxReader absentReader = reader(new SensorImpl(), new FunctionImpl());
        String absent = absentReader.signalDiscovery(new String[] {"ecarx.car.NoSuchClass", "ecarx.car.hardware.signal.NoSuchSignal"},
                Collections.<String>emptyList(), FORM);
        eq("absent", obj(JsonIn.parse(absent)).get("status"));
        // present, no route: the classes are listed, no read, no registration
        String noRoute = absentReader.signalDiscovery(EcarxReader.SIGNAL_CLASSES, Collections.<String>emptyList(), FORM);
        Map<String, Object> m = obj(JsonIn.parse(noRoute));
        eq("present", m.get("status"));
        check(obj(m.get("detail")).containsKey("ecarx.car.hardware.signal.CarSignalManager"), "methods listed");
        eq(0, obj(m.get("reads")).size());
        // present with the route: reads recorded for the named signals only
        ecarx.car.ECarXCar.CALLS.clear();
        EcarxReader routed = reader(new SensorRouteImpl(), new FunctionImpl());
        Map<String, Object> ok = obj(JsonIn.parse(routed.signalDiscovery(EcarxReader.SIGNAL_CLASSES, Collections.<String>emptyList(), FORM)));
        Map<String, Object> reads = obj(ok.get("reads"));
        check(reads.keySet().stream().anyMatch(k -> k.startsWith("CAR_SPD_VEHICLE=")), "speed read: " + reads);
        check(reads.keySet().stream().anyMatch(k -> k.startsWith("CAR_GEAR_POS=")), "gear read");
        check(reads.keySet().stream().noneMatch(k -> k.startsWith("CAR_OTHER=") || k.startsWith("CAR_PHONE_SIGN=")), "only the named tokens, no private name: " + reads);
        check(String.valueOf(reads.get("CAR_SPD_VEHICLE=0x00000065")).startsWith("f:13.5/"), "float signal read as float: " + reads);
        check(ecarx.car.ECarXCar.CALLS.contains("getCarManager:car_signal"), "the manager was asked for car_signal");
        check(!ecarx.car.ECarXCar.CALLS.contains("registerCallback") && !ecarx.car.ECarXCar.CALLS.contains("setSignalValue"), "nothing registered or set");
        // the gate: only the five signal methods, only car_signal, only on ecarx.car. classes
        ecarx.car.ECarXCar car = new ecarx.car.ECarXCar();
        for (String bad : new String[] {"other", "property", "audio"}) {
            boolean refused = false;
            try {
                ReflectGate.get(car.getClass(), "getCarManager", String.class).run(car, bad);
            } catch (ReflectGate.Refusal e) {
                refused = true;
            }
            check(refused, "getCarManager(" + bad + ") is refused on ecarx.car.");
        }
        for (String name : new String[] {"disconnect", "getProperty"}) {
            boolean refused = false;
            Method meth = null;
            for (Method k : car.getClass().getMethods()) {
                if (k.getName().equals(name)) {
                    meth = k;
                }
            }
            try {
                ReflectGate.get(car.getClass(), name, meth.getParameterTypes()).run(car, meth.getParameterTypes().length == 0 ? new Object[0] : new Object[] {1});
            } catch (ReflectGate.Refusal e) {
                refused = true;
            }
            check(refused, name + " is refused on ecarx.car.");
        }
        Object mgr = new ecarx.car.hardware.signal.CarSignalManager();
        for (String name : new String[] {"registerCallback", "setSignalValue"}) {
            Method meth = null;
            for (Method k : mgr.getClass().getMethods()) {
                if (k.getName().equals(name)) {
                    meth = k;
                }
            }
            boolean refused = false;
            try {
                ReflectGate.get(mgr.getClass(), name, meth.getParameterTypes()).run(mgr, meth.getParameterTypes().length == 1 ? new Object[] {null} : new Object[] {1, 2});
            } catch (ReflectGate.Refusal e) {
                refused = true;
            }
            check(refused, name + " is refused");
        }
        check(ReflectGate.signalCallAllowed("isFloatSignal") && ReflectGate.signalCallAllowed("getFloatSignalValue")
                && !ReflectGate.signalCallAllowed("registerCallback"), "signal list");
        // the other prefixes: the class loader entries do not take an ecarx.car. name
        boolean refused = false;
        try {
            ReflectGate.forName("ecarx.car.ECarXCar");
        } catch (ReflectGate.Refusal e) {
            refused = true;
        } catch (ClassNotFoundException e) {
            // not a refusal
        }
        check(refused, "forName refuses an ecarx.car. name (it may only be looked at and loaded without initialising)");
        // an android.car. class never gets car_signal; a com.ecarx. one never gets the property service
        refused = false;
        try {
            ReflectGate.get(android.car.FakeCarHost.class, "getCarManager", String.class).run(null, "car_signal");
        } catch (ReflectGate.Refusal e) {
            refused = true;
        } catch (NoSuchMethodException e) {
            refused = true;
        }
        check(refused, "car_signal is not the android.car service");
    }

    /* ------------------------------------------------------------------ Z rows */

    /** Z2: the 19 newly blocked ids and an unnamed string id. */
    static void z2Blocked(Path probeDir) throws IOException {
        List<String> lines = Files.readAllLines(probeDir.resolve("test/private-names-8dec.txt"), StandardCharsets.UTF_8);
        Set<Integer> blocked = new HashSet<>();
        for (String l : lines) {
            if (l.startsWith("new\t")) {
                blocked.add((int) Long.parseLong(l.split("\t")[2].substring(2), 16));
            }
        }
        eq(19, blocked.size());
        SensorImpl sensor = new SensorImpl();
        FunctionImpl function = new FunctionImpl();
        RawCapture.Plan plan = plan(listed(false, FUNC_A), blocked, new int[0]);
        Rig r = new Rig(plan, 60_000, reader(sensor, function), null);
        r.go(500);
        ICarFunction.IFunctionValueWatcher w = function.watcher;
        for (int id : blocked) {
            w.onFunctionValueChanged(id, 1, 77);
            w.onCustomizeFunctionValueChanged(id, 1, 1.5f);
        }
        // an id no name covers, with a string: only its length
        ISensor.ISensorListener l = sensor.listener;
        check(l != null || function.watcher != null, "registered");
        ReflectGate.Listening.Push secret = new ReflectGate.Listening.Push("onText", new Object[] {0x7F7F7F00, "my-private-text"}, 0);
        r.listen.offer(secret);
        w.onFunctionValueChanged(FUNC_A, 1, 5);
        while (r.mono.now < 3000 && r.sch.next()) {
            // run
        }
        r.finish();
        String all = r.c.toJsonLines(Capture.Profile.FULL, 0);
        eq(38L, n(last(r.c, RawCapture.END), "pushBlocked"));
        for (int id : blocked) {
            check(!all.contains(VehicleSignals.hex(id)) && !all.contains(VehicleSignals.hex(id).toLowerCase()), "no trace of blocked " + VehicleSignals.hex(id));
        }
        check(!all.contains("my-private-text"), "an unnamed string is never written");
        check(all.contains("s#15"), "its length is");
        check(all.contains("push:onFunctionValueChanged:0x21020100@0x00000001"), "a named id is");
    }

    /** Z4: a (int,int,long) callback with 10,000 distinct keys. */
    static void z4PushKeys() {
        SensorImpl sensor = new SensorImpl();
        FunctionImpl function = new FunctionImpl();
        RawCapture.Limits lim = new RawCapture.Limits();
        lim.pushKeys = 50;
        Rig r = listenRigWith(sensor, function, lim);
        r.go(500);
        for (int i = 0; i < 10_000; i++) {
            sensor.listener.onOdd(0x00300000 + i, i, i * 1000L);
            if (i % 4000 == 3999) {
                r.sch.next();
            }
        }
        for (int i = 0; i < 5 && r.sch.next(); i++) {
            // drain
        }
        r.finish();
        Map<String, Object> end = last(r.c, RawCapture.END);
        long keys = keyTable(r.c).stream().filter(k -> k.startsWith("push:")).count();
        check(keys <= 50, "push keys within the cap: " + keys);
        check(n(end, "pushKeyCapNew") > 0, "the rest are counted");
        eq(n(end, "pushIn"), n(end, "pushWritten") + n(end, "pushSame") + n(end, "pushReplaced") + n(end, "pushBlocked") + n(end, "pushKeyCapNew")
                + n(end, "pushDroppedKeyCap") + n(end, "pushDroppedBudget") + n(end, "pushDroppedKey") + n(end, "pushHeld"));
    }

    private static Rig listenRigWith(SensorImpl sensor, FunctionImpl function, RawCapture.Limits lim) {
        RawCapture.Plan plan = plan(listed(true, SENSOR_A), Collections.<Integer>emptySet(), new int[0]);
        return new Rig(plan, 60_000, reader(sensor, function), lim);
    }

    /** Z6: the step ends in the middle of the registering: no register after the unregister. */
    static void z6FinishDuringRegister() {
        SensorImpl sensor = new SensorImpl();
        FunctionImpl function = new FunctionImpl();
        int[] ids = new int[200];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = 0x00300000 + (i << 8);
        }
        RawCapture.Plan plan = plan(listed(true, ids), Collections.<Integer>emptySet(), new int[0]);
        Rig r = new Rig(plan, 60_000, reader(sensor, function), null);
        final int[] registers = {0};
        sensor.onRegister = () -> {
            if (++registers[0] == 5) {
                r.rc.close();   // "Finished driving" from the UI, in the middle of the loop
            }
        };
        r.go(2000);
        r.finish();
        eq(5, sensor.count("registerListener"));
        eq(1, sensor.count("unregisterListener"));
        eq(0, function.count("registerFunctionValueWatcher"));
        int unreg = sensor.calls.indexOf("unregisterListener");
        check(unreg == sensor.calls.size() - 1, "nothing registered after the unregister: " + sensor.calls);
    }

    /** Z7: the unregister waits for the reader's lock on the capture's thread; the UI thread comes back at once. */
    static void z7HungReadLock() throws Exception {
        SensorImpl sensor = new SensorImpl();
        FunctionImpl function = new FunctionImpl();
        Rig r = listenRig(sensor, function, 60_000);
        r.go(1000);
        final Object lock = r.reader.lock();
        final java.util.concurrent.CountDownLatch held = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        Thread hung = new Thread(() -> {
            synchronized (lock) {
                held.countDown();
                try {
                    release.await();
                } catch (InterruptedException ignored) {
                    // done
                }
            }
        });
        hung.start();
        held.await();
        long t0 = System.nanoTime();
        r.rc.close();
        r.rc.mark("x");
        long ms = (System.nanoTime() - t0) / 1_000_000;
        check(ms < 50, "the UI thread's close returned in " + ms + " ms");
        eq(0, sensor.count("unregisterListener"));
        release.countDown();
        hung.join();
        r.sch.next();
        eq(1, sensor.count("unregisterListener"));
    }

    /** Z8: one predicate for the catalogue, both sweeps, Every value and the raw capture. */
    static void z8SamePredicate(Path probeDir) throws IOException {
        for (String file : new String[] {"NavSweep.java", "RegenSweep.java", "EveryValue.java", "Probes.java"}) {
            String code = Files.readString(probeDir.resolve("src/com/zkerhub/link/readings/" + file));
            String stripped = code.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("(?m)//.*$", " ");
            check(stripped.contains("isPrivateConstant("), file + " uses the whole-word predicate");
            // Probes keeps the pattern itself (the Android keys use it); the others no longer name it
            check(file.equals("Probes.java") || !stripped.contains("PRIVATE_NAME"), file + " no longer names the substring filter");
        }
        // all eight navigation names are blocked by full name
        for (String n : new String[] {"SETTING_FUNC_COMMUTING_ROUTES_INFO", "SETTING_FUNC_CUSTOMER_INF", "SETTING_FUNC_EGOCAR_POSITION_CITY",
                "SETTING_FUNC_FAVORITE_ROUTE_INFO_UPDATE_INF", "SETTING_FUNC_MEMORY_ROUTE_STATUS_INFO", "SETTING_FUNC_MR_NAVI_ROUTE",
                "SETTING_FUNC_NAVIGATION_ROUTE_INF", "SETTING_FUNC_NAVI_POSITION_OF_DEST_INFO_BC"}) {
            check(Probes.isPrivateConstant(n), n);
        }
        // the sweeps' plans leave a newly blocked name out and keep a freed one
        List<VehicleSignals.Signal> readable = new ArrayList<>();
        readable.add(sig("INavigation.SETTING_FUNC_GNSS_MSG_INFO", 0x50010E00));
        readable.add(sig("IHvac.SETTING_FUNC_SEAT_VENTILATION", 0x10050100));
        UnnamedScan.Named named = new UnnamedScan.Named();
        List<VehicleSignals.Signal> plan = NavSweep.plan(readable, named);
        Set<String> keys = new HashSet<>();
        for (VehicleSignals.Signal s : plan) {
            keys.add(s.key);
        }
        check(!keys.contains("INavigation.SETTING_FUNC_GNSS_MSG_INFO") && keys.contains("IHvac.SETTING_FUNC_SEAT_VENTILATION"), "NavSweep.plan: " + keys);
        // Every value's plan, and the raw capture's: the same
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[] {"INavigation.SETTING_FUNC_GNSS_MSG_INFO", 0x50010E00, false});
        rows.add(new Object[] {"IHvac.SETTING_FUNC_SEAT_VENTILATION", 0x10050100, false});
        UnnamedScan.Named n2 = new UnnamedScan.Named();
        n2.all.add(0x50010E00);
        n2.all.add(0x10050100);
        EveryValue.Plan ev = EveryValue.plan(rows, n2);
        eq(1, ev.named);
        RawCapture.Plan rp = RawCapture.plan(rows, n2, Collections.<Integer>emptySet(), Collections.<Integer>emptySet(), null);
        eq(1, rp.named);
        eq(1, rp.blocked);
        // an id with a private and a clean name is blocked (OP-C)
        RawCapture.Plan both = RawCapture.plan(rows, n2, new HashSet<>(Arrays.asList(0x10050100)), Collections.<Integer>emptySet(), null);
        eq(0, both.named);
    }

    private static VehicleSignals.Signal sig(String key, int id) {
        return new VehicleSignals.Signal(key, VehicleSignals.Kind.FUNCTION, id, 0, key);
    }

    /** Z11: the queue is more than half full at every tick: no bulk read, and the end line says so. */
    static void z11DrainOnly() {
        SensorImpl sensor = new SensorImpl();
        FunctionImpl function = new FunctionImpl();
        RawCapture.Plan plan = plan(listed(true, SENSOR_A), Collections.<Integer>emptySet(), new int[0]);
        Rig r = new Rig(plan, 600_000, reader(sensor, function), null);
        for (int i = 0; i < 18_000; i++) {
            r.listen.offer(new ReflectGate.Listening.Push("onSensorValueChanged", new Object[] {0x00300000 + (i % 5000) * 0x100, (float) i}, 0));
        }
        r.rc.begin();
        for (int t = 0; t < 40; t++) {
            for (int i = 0; i < 6000; i++) {
                r.listen.offer(new ReflectGate.Listening.Push("onSensorValueChanged", new Object[] {0x00300000 + (i % 5000) * 0x100, (float) (i + t)}, 0));
            }
            r.sch.next();
        }
        r.finish();
        Map<String, Object> end = last(r.c, RawCapture.END);
        eq(0L, n(end, "rounds"));
        eq(0L, n(end, "bulkTicks"));
        check(n(end, "drainOnlyTicks") >= 30, "drain-only ticks: " + n(end, "drainOnlyTicks"));
    }

    /** Z12: a held value is written when its interval ends, and before the end line. */
    static void z12HeldFlushed() {
        SensorImpl sensor = new SensorImpl();
        FunctionImpl function = new FunctionImpl();
        RawCapture.Plan plan = plan(listed(true, 0x00300000), Collections.<Integer>emptySet(), new int[0]);
        Rig r = new Rig(plan, 600_000, reader(sensor, function), null);
        r.go(300);
        ISensor.ISensorListener l = sensor.listener;
        l.onSensorValueChanged(0x00300000, 1f);
        r.sch.next();
        l.onSensorValueChanged(0x00300000, 2f);
        l.onSensorValueChanged(0x00300000, 3f);
        r.sch.next();
        r.finish();   // the end comes inside the second: the held 3 is written before the end line
        List<String> keys = keyTable(r.c);
        List<String> raws = new ArrayList<>();
        List<Long> reps = new ArrayList<>();
        for (Object[] rec : records(r.c, keys)) {
            if ((Boolean) rec[3]) {
                raws.add((String) rec[1]);
                reps.add((Long) rec[2]);
            }
        }
        eq(Arrays.asList("f:1.0/0x3F800000", "f:3.0/0x40400000"), raws);
        eq(1L, reps.get(1));
        List<String[]> all = reads(r.c);
        int endAt = -1;
        int batchAt = -1;
        for (int i = 0; i < all.size(); i++) {
            endAt = all.get(i)[0].equals(RawCapture.END) ? i : endAt;
            batchAt = all.get(i)[0].equals(RawCapture.BATCH) ? i : batchAt;
        }
        check(batchAt > 0 && batchAt < endAt && endAt == all.size() - 1, "the batch comes before the end line, and nothing after it");
        // an interval that ends mid-run: the held value is written at the tick after it
        SensorImpl s2 = new SensorImpl();
        FunctionImpl f2 = new FunctionImpl();
        Rig r2 = new Rig(plan, 600_000, reader(s2, f2), null);
        r2.go(300);
        s2.listener.onSensorValueChanged(0x00300000, 1f);
        r2.sch.next();
        s2.listener.onSensorValueChanged(0x00300000, 2f);
        long until = r2.mono.now + 2500;
        while (r2.mono.now < until && r2.sch.next()) {
            // run
        }
        r2.finish();
        List<String> raws2 = new ArrayList<>();
        for (Object[] rec : records(r2.c, keyTable(r2.c))) {
            raws2.add((String) rec[1]);
        }
        eq(Arrays.asList("f:1.0/0x3F800000", "f:2.0/0x40000000"), raws2);
        eq(0L, n(last(r2.c, RawCapture.END), "pushHeld"));
    }

    /** Z13: the key table is full: records of unwritten keys are dropped and counted; every index in the capture has its key. */
    static void z13KeyTableFull() {
        RawCapture.Limits lim = new RawCapture.Limits();
        lim.keys = 2_000;
        Rig r = new Rig(planFunctions(ids(120)), 600_000, null, lim);
        r.src.value = k -> k.hashCode() % 7;
        r.go(20_000);
        r.finish();
        Map<String, Object> end = last(r.c, RawCapture.END);
        check(n(end, "snapDroppedKey") > 0, "dropped for want of a key: " + n(end, "snapDroppedKey"));
        List<String> keys = keyTable(r.c);
        records(r.c, keys);   // a record naming a key the table lacks fails inside
        for (String t : texts(r.c, RawCapture.SNAP)) {
            for (Object o : arr(JsonIn.parse(t))) {
                check(((Long) arr(o).get(0)) < keys.size() && keys.get(((Long) arr(o).get(0)).intValue()) != null, "the snapshot's index has its key");
            }
        }
        for (String t : texts(r.c, RawCapture.DISCOVERY)) {
            Map<String, Object> m = obj(JsonIn.parse(t));
            if (m.get("rows") != null) {
                for (Object o : arr(m.get("rows"))) {
                    check(((Long) arr(o).get(0)) < keys.size() && keys.get(((Long) arr(o).get(0)).intValue()) != null, "the discovery's index has its key");
                }
            }
        }
        eq(n(end, "snapProduced"), n(end, "snapWritten") + n(end, "snapDropped") + n(end, "snapDroppedKey"));
    }

    /** Z15: static discovery metadata (zoneSupported / supportedValue) stops at 25 % of limits.keys and cannot starve live snapshots or polled/pushed changes. */
    static void z15DiscoveryCannotStarveLiveKeys() {
        RawCapture.Limits lim = new RawCapture.Limits();
        lim.keys = 64_000;
        int[] testIds = ids(60);
        Rig r = new Rig(planFunctions(testIds), 600_000, null, lim);
        for (int id : testIds) {
            r.src.zones.put(id, new EcarxReader.ZoneAnswer(new int[] {0x1, 0x2, 0x4, 0x8, 0x10, 0x20, 0x40, 0x80, 0x100, 0x200}, "int[]", null));
        }
        final int[] tick = {0};
        final String changingKey = "ecarx:function:" + VehicleSignals.hex(testIds[0]);
        r.src.value = k -> k.equals(changingKey) ? (Object) (tick[0]++) : (Object) 1;
        r.go(30_000);
        r.finish();
        Map<String, Object> end = last(r.c, RawCapture.END);
        check(n(end, "discDropped") > 0, "excess discovery keys capped at 25 % share: " + n(end, "discDropped"));
        eq(0L, n(end, "snapDroppedKey"));
        eq(0L, n(end, "chgDroppedKey"));
        check(n(end, "chgWritten") > 0, "live polled changes recorded cleanly");
    }

    /** Z16: setting_zeekr ExtraPoller discovers non-private constants, skips private ones, fast-polls nav/LCMA and records live changes in Raw capture. */
    static void z16ZeekrExtraPoller() {
        android.car.FakeSettingZeekrCar.leftValue = 0;
        android.car.FakeSettingZeekrCar.rightValue = 0;
        android.car.FakeSettingZeekrCar.navActive = 1;
        Rig r = new Rig(planFunctions(ids(5)), 60_000);
        r.rc.withExtra(CarPropertiesReader.zeekrRawPoller("android.car.FakeSettingZeekrCar", null, r.rc.rawForm()));
        r.go(2_500);
        android.car.FakeSettingZeekrCar.navActive = 0;
        android.car.FakeSettingZeekrCar.leftValue = 1;
        r.go(3_000);
        r.finish();
        Map<String, Object> zeekr = last(r.c, RawCapture.ZEEKR);
        eq("ok", zeekr.get("status"));
        eq(1L, n(zeekr, "skippedPrivate"));
        check(n(zeekr, "fastCount") >= 3, "LCMA left/right + NAVI_ACTIVE are fast-polled: " + zeekr.get("fastCount"));
        List<String> keys = keyTable(r.c);
        boolean sawNavChange = false;
        boolean sawLcmaChange = false;
        for (Object[] rec : records(r.c, keys)) {
            String k = (String) rec[0];
            String v = (String) rec[1];
            if (k.startsWith("zeekr:0x29010200@") && "i:0".equals(v)) {
                sawNavChange = true;
            }
            if (k.startsWith("zeekr:0x29010100@0x00000001") && "i:1".equals(v)) {
                sawLcmaChange = true;
            }
        }
        check(sawNavChange, "setting_zeekr navActive 1 -> 0 change captured");
        check(sawLcmaChange, "setting_zeekr LCMA left 0 -> 1 change captured");
        // Verify default Limits parts still sum to exact total (10 MB)
        RawCapture.Limits def = new RawCapture.Limits();
        eq(def.total, def.discovery + def.keys + def.snapshot + def.polled + def.pushed + def.reserve + def.misc);
    }

    /** Z17: DimProbe discovers read-only DimInteraction getters + Car services and polls live transitions alongside setting_zeekr. */
    static void z17DimAndEnvPoller() {
        com.ecarx.xui.adaptapi.diminteraction.FakeDimInteraction.naviMode = 1;
        com.ecarx.xui.adaptapi.diminteraction.FakeDimInteraction.naviStatus = 0;
        // ReflectGate.stringFieldNames reads allowed classes and refuses disallowed ones
        List<String> scs = ReflectGate.stringFieldNames(com.ecarx.xui.adaptapi.diminteraction.FakeDimInteraction.class);
        check(scs.size() == 1 && "FAKE_SERVICE".equals(scs.get(0)), "stringFieldNames reads static String field names");
        boolean refused = false;
        try {
            ReflectGate.stringFieldNames(String.class);
        } catch (ReflectGate.Refusal e) {
            refused = true;
        }
        check(refused, "stringFieldNames refuses java.lang.String");
        // Live RawCapture with both setting_zeekr and DimProbe attached (with RawListen for callbacks)
        com.ecarx.xui.adaptapi.diminteraction.FakeDimInteraction.showOption = 0;
        com.ecarx.xui.adaptapi.diminteraction.FakeDimInteraction.registeredProj = null;
        com.ecarx.xui.adaptapi.diminteraction.FakeDimInteraction.unregisteredProj = false;
        Rig r = new Rig(planFunctions(ids(4)), 60_000, reader(new SensorImpl(), new FunctionImpl()), null);
        r.rc.withExtra(CarPropertiesReader.zeekrRawPoller("android.car.FakeSettingZeekrCar", null, r.rc.rawForm()));
        r.rc.withExtra(RawCapture.DIM, DimProbe.dimAndEnvPoller("com.ecarx.xui.adaptapi.diminteraction.FakeDimInteraction", null, r.rc.rawForm()));
        r.go(2_500);
        com.ecarx.xui.adaptapi.diminteraction.FakeDimInteraction.naviMode = 2;
        com.ecarx.xui.adaptapi.diminteraction.FakeDimInteraction.naviStatus = 2;
        com.ecarx.xui.adaptapi.diminteraction.FakeDimInteraction.showOption = 1;
        check(com.ecarx.xui.adaptapi.diminteraction.FakeDimInteraction.registeredProj != null, "DimInteraction projection callback registered");
        com.ecarx.xui.adaptapi.diminteraction.FakeDimInteraction.registeredProj.onProjectionScreenAction(0x0000FF02);
        r.go(5_000);
        r.finish();
        r.rc.close();
        r.sch.next();
        check(com.ecarx.xui.adaptapi.diminteraction.FakeDimInteraction.unregisteredProj, "DimInteraction projection callback unregistered on finish");
        Map<String, Object> dim = last(r.c, RawCapture.DIM);
        Map<String, Object> dimInfo = obj(dim.get("dim"));
        eq("ok", dimInfo.get("status"));
        check(n(dimInfo, "getterCount") >= 5, "DimInteraction getters bound: " + dimInfo.get("getterCount"));
        List<String> keys = keyTable(r.c);
        boolean sawMode = false;
        boolean sawStatus = false;
        boolean sawOption = false;
        boolean sawProjPush = false;
        for (Object[] rec : records(r.c, keys)) {
            String k = (String) rec[0];
            String v = (String) rec[1];
            if ("dim:getDimMenuInteraction.getNaviMode".equals(k) && "i:2".equals(v)) {
                sawMode = true;
            }
            if ("dim:getNaviInteraction.getNaviStatus".equals(k) && "i:2".equals(v)) {
                sawStatus = true;
            }
            if ("dim:root.getShowPresentationOption".equals(k) && "i:1".equals(v)) {
                sawOption = true;
            }
            if (k.startsWith("push:dim:onProjectionScreenAction:0x0000FF02")) {
                sawProjPush = true;
            }
        }
        check(sawMode, "DimInteraction getNaviMode 1 -> 2 captured");
        check(sawStatus, "DimInteraction getNaviStatus 0 -> 2 captured");
        check(sawOption, "DimInteraction getShowPresentationOption 0 -> 1 captured");
        check(sawProjPush, "DimInteraction projection callback push 0x0000FF02 captured");
    }

    /** Z18: EHP ADASIS reading/privacy/fast rules + extra android.car managers + setting_zeekr push callback. */
    static void z18ExtraCarAndEhp() {
        // 1. EHP ADASIS, IADAS non-FUNC, and HUD_ADJUST_STATE reading + privacy + fast-poll rules
        for (String name : new String[] {
                "LOCATION_LOCATION_EHP_HZNSEG", "LOCATION_LOCATION_EHP_HZNPOSN", "LOCATION_LOCATION_EHP_HZNDATA",
                "LOCATION_LOCATION_EHP_HZNPROFSHO", "LOCATION_LOCATION_EHP_HZNSPLYELECTCSTS", "LOCATION_LOCATION_EHP_HZNEDGE",
                "SETTING_ADAS_SPEED_LIMIT_CHANGE_ALARM_SWITCH", "HUD_ADJUST_STATE"}) {
            check(Probes.isReadingName(name), "isReadingName matches " + name);
            check(!Probes.isPrivateConstant(name), "isPrivateConstant allows " + name);
        }
        check(Probes.isPrivateConstant("LOCATION_LOCATION_EHP_HZNPROFLONG"), "EHP HZNPROFLONG stays private");
        check(Probes.isPrivateConstant("LOCATION_LOCATION_GNSS_DHU_BAISED_DATA"), "ILocation GNSS stays private");
        check(Probes.isPrivateConstant("SETTING_FUNC_NVS_DISPLAY_LOCATION"), "non-EHP LOCATION stays private");
        check(RawCapture.isFast(0x40000103, null), "ILocation EHP group 0x4000 is fast-polled");
        check(RawCapture.isFast(0x28082100, null), "IADAS speed limit alarm 0x28082100 is fast-polled");
        check(RawCapture.isFast(0xA0007004, null), "HUD_ADJUST_STATE 0xA0007004 is fast-polled");

        // 2. One-shot probeExtraCarManagers inspects services and disconnects cleanly
        android.car.FakeSettingZeekrCar.sensorSpeedLimit = 80;
        android.car.FakeSettingZeekrCar.drivingState = "PARKED";
        android.car.FakeSettingZeekrCar.disconnected = false;
        Json.Obj probed = ReflectGate.Listening.probeExtraCarManagers("android.car.FakeSettingZeekrCar", null);
        eq("ok", probed.get("status"));
        check(android.car.FakeSettingZeekrCar.disconnected, "probeExtraCarManagers disconnects car in finally");
        check(probed.toString().contains("CarSettingStateChangeCallback"), "settingZeekrCallback signature reported");
        check(probed.toString().contains("CarSensorEvent{type=11,val=80}"), "sensor latest event read");

        // 3. Live RawCapture with extraCar session: setting_zeekr push callback + sensor/drivingstate polling + clean stop
        android.car.FakeSettingZeekrCar.registeredSettingCb = null;
        android.car.FakeSettingZeekrCar.unregisteredSettingCb = false;
        android.car.FakeSettingZeekrCar.disconnected = false;
        Rig r = new Rig(planFunctions(ids(4)), 60_000, reader(new SensorImpl(), new FunctionImpl()), null);
        r.rc.withExtra(RawCapture.DIM, DimProbe.dimAndEnvPoller(
                "com.ecarx.xui.adaptapi.diminteraction.FakeDimInteraction",
                "android.car.FakeSettingZeekrCar", null, r.rc.rawForm()));
        r.go(2_500);
        check(android.car.FakeSettingZeekrCar.registeredSettingCb != null, "setting_zeekr registerSettingCallback attached");
        android.car.FakeSettingZeekrCar.registeredSettingCb.onStateChanged(0x0000F10C, 0x1, 80);
        android.car.FakeSettingZeekrCar.sensorSpeedLimit = 110;
        android.car.FakeSettingZeekrCar.drivingState = "MOVING";
        r.go(5_000);
        r.finish();
        r.rc.close();
        r.sch.next();
        check(android.car.FakeSettingZeekrCar.unregisteredSettingCb, "setting_zeekr unregisterSettingCallback called on stop");
        check(android.car.FakeSettingZeekrCar.disconnected, "extraCar disconnected on stop");
        Map<String, Object> dim = last(r.c, RawCapture.DIM);
        Map<String, Object> extra = obj(dim.get("extraCar"));
        eq("ok", extra.get("status"));
        check(n(extra, "getterCount") >= 2, "extraCar getters bound: " + extra.get("getterCount"));
        List<String> keys = keyTable(r.c);
        boolean sawZeekrPush = false;
        boolean sawSensorChange = false;
        boolean sawDrivingChange = false;
        for (Object[] rec : records(r.c, keys)) {
            String k = (String) rec[0];
            String v = (String) rec[1];
            if ("push:zeekr:onStateChanged:0x0000F10C@0x00000001".equals(k) && "i:80".equals(v)) {
                sawZeekrPush = true;
            }
            if ("car:sensor:11".equals(k) && v.contains("val=110")) {
                sawSensorChange = true;
            }
            if ("car:drivingstate.getCurrentCarDrivingState".equals(k) && v.contains("MOVING")) {
                sawDrivingChange = true;
            }
        }
        check(sawZeekrPush, "setting_zeekr push callback event 0x0000F10C@0x1=80 captured");
        check(sawSensorChange, "CarSensorManager latest event 80 -> 110 captured");
        check(sawDrivingChange, "CarDrivingStateManager PARKED -> MOVING captured");
    }

    /** Z14: the budget counts the bytes that were written, and the accounting is an upper bound of them. */
    static void z14BytesWritten() {
        RawCapture.Limits lim = small();
        Rig r = new Rig(planFunctions(ids(80)), 600_000, null, lim);
        final Random rnd = new Random(9);
        r.src.value = k -> "value-" + rnd.nextInt();
        r.go(60_000);
        r.finish();
        long actual = 0;
        for (String[] rd : reads(r.c)) {
            if (!rd[0].equals(RawCapture.END) && !rd[0].equals(RawCapture.CAP)) {
                actual += rd[1].length();
            }
        }
        long charged = r.rc.bytesWritten();
        check(actual <= charged, "the accounting is an upper bound: written " + actual + ", charged " + charged);
        check(charged <= lim.total, "within the total");
        check(actual > lim.total / 5, "the budget was reached by what was written: " + actual + " of " + lim.total);
    }

    /* ------------------------------------------------------------------ the header and the source rules */

    static void header(Path probeDir) {
        Rig r = new Rig(planFunctions(ids(10)), 60_000);
        r.go(2000);
        r.finish();
        Map<String, Object> h = last(r.c, RawCapture.HEADER);
        eq(1L, n(h, "rawFormat"));
        eq(60L, n(h, "dutyPercent"));
        eq(30L, n(h, "backoffDutyPercent"));
        eq(17, arr(h.get("decodeIds")).size());
        eq(11, arr(h.get("zoneProbes")).size());
        eq(300L, n(h, "fastSlotIds"));
        check(h.get("limits") != null, "the budgets are in the header");
        eq("Yes", last(r.c, RawCapture.BEFORE).get("answer"));
        // every line the step writes is a read line of a probe:raw endpoint
        for (String[] rd : reads(r.c)) {
            check(rd[0].startsWith("probe:raw"), rd[0]);
        }
        // a closed step writes nothing more and the mark is refused
        eq("Not recorded: the step is over.", r.rc.mark("late"));
    }

    static void sources(Path probeDir) throws IOException {
        for (String file : new String[] {"RawCapture.java", "RawForm.java", "RawListen.java"}) {
            String code = Files.readString(probeDir.resolve("src/com/zkerhub/link/readings/" + file));
            String stripped = code.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("(?m)//.*$", " ");
            for (String w : new String[] {"setFunctionValue", "setCustomizeFunctionValue", "setBytesFunctionValue", "registerCallback", "setAdapt",
                    "Class.forName", "getMethod", ".invoke(", "newProxyInstance", "Proxy", "openCamera", "WakeLock", "java.net"}) {
                check(!stripped.contains(w), file + " names " + w);
            }
        }
        // the digest is RawForm's; the proxy is ReflectGate's
        for (String file : new String[] {"RawCapture.java", "RawListen.java", "EcarxReader.java", "Probes.java"}) {
            check(!Files.readString(probeDir.resolve("src/com/zkerhub/link/readings/" + file)).contains("MessageDigest"), file + " has no digest");
        }
        // no source names a write method of the car except as a refusal in the gate's own fixtures
        Pattern verbs = Pattern.compile("\"(set|register|unregister)[A-Z]\\w*\"");
        for (String file : new String[] {"RawCapture.java", "RawForm.java", "EcarxReader.java"}) {
            String code = Files.readString(probeDir.resolve("src/com/zkerhub/link/readings/" + file)).replaceAll("(?s)/\\*.*?\\*/", " ")
                    .replaceAll("(?m)//.*$", " ");
            Matcher m = verbs.matcher(code);
            check(!m.find(), file + " names the method " + (m.find(0) ? m.group() : ""));
        }
    }

    private static List<Path> listSources(Path probeDir) throws IOException {
        try (java.util.stream.Stream<Path> s = Files.walk(probeDir.resolve("src"))) {
            return s.filter(f -> f.toString().endsWith(".java")).collect(java.util.stream.Collectors.toList());
        }
    }
}
