package com.zkerhub.link.readings;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

/**
 * Read-only access to Android's own car property service ({@code android.car.Car}, the property manager). The one
 * class in the probe allowed to touch {@code android.car}. Every call goes through {@link #call} and so through
 * {@link ReflectGate}, which refuses any method not on {@link #ALLOWED} and anything that looks like a write, a
 * registration or a subscription ({@link #FORBIDDEN}); the property manager is only ever asked for the
 * {@code "property"} service. Getters only: nothing is set, subscribed or registered, so there is nothing to leave
 * behind. {@code ProbeTests} fails the build if this file names a setter.
 *
 * <p>The scan is pure (a {@link Backend} is passed in), so its rules run on the JVM against a fake car.</p>
 */
final class CarPropertiesReader {
    static final String CAR_CLASS = "android.car.Car";
    static final String IDS_CLASS = "android.car.VehiclePropertyIds";
    static final String PROPERTY_SERVICE = ReflectGate.PROPERTY_SERVICE;
    static final String ZEEKR_SERVICE = ReflectGate.Listening.SETTING_ZEEKR_SERVICE;
    /** Blind-spot mirror lamp property on setting_zeekr (credits: dts88/zeekr-shortcut-car PR #174, kitnipanz/7xdash-companion). */
    static final String LCMA_NAME = "ID_SETTING_FUNC_LCMA_INDCN_DATA";
    static final int LCMA_AREA_LEFT = 0x1;
    static final int LCMA_AREA_RIGHT = 0x4;

    /** The only methods this class will ever invoke. */
    static final Set<String> ALLOWED = ReflectGate.CAR_ALLOWED;

    /** Refused even if listed above. */
    static final Pattern FORBIDDEN = ReflectGate.CAR_FORBIDDEN;

    /** Caps: properties listed, areas read per property, characters per value, and the whole scan's time. */
    static final int MAX_PROPERTIES = 600;
    static final int MAX_AREAS = 16;
    static final int MAX_VALUE_CHARS = 120;
    static final int MAX_ARRAY_ITEMS = 16;
    /** All listed rows together; the rest of the properties are only counted. */
    static final int MAX_ROW_CHARS = 50_000;
    static final long SCAN_BUDGET_MS = 15_000;
    /** The setting_zeekr listing holds 790 properties (the 600 cap left 439 unread, refuter 01 F1), so it has its own, higher caps. */
    static final int MAX_ZEEKR_PROPERTIES = 1200;
    static final int MAX_ZEEKR_ROW_CHARS = 250_000;
    /** The time kept back from the hard timeout, so the setting_zeekr scan ends and reports before the section is cut. */
    static final long ZEEKR_MARGIN_MS = 1_500;
    /** Nothing here may keep the section longer than this, even a blocked createCar. */
    static final long HARD_TIMEOUT_MS = 20_000;

    static boolean isAllowed(String methodName) {
        return ReflectGate.carAllowed(methodName);
    }

    /** One property the car lists. */
    static final class Prop {
        final int id;
        final String name;
        final Class<?> type;
        final int[] areas;

        Prop(int id, String name, Class<?> type, int[] areas) {
            this.id = id;
            this.name = name;
            this.type = type;
            this.areas = areas;
        }
    }

    /** What the scan asks of the car. {@link #read} throws {@link SecurityException} when the property needs a permission. */
    interface Backend {
        List<Prop> list() throws Exception;

        Object read(Prop p, int area) throws Exception;
    }

    /** The outcome of one section run. {@code status}: ok, absent, denied, timeout, error. */
    static final class Scan {
        String status = "ok";
        String error;
        String reason;
        int propertyCount;
        int named;
        int read;
        int denied;
        int failed;
        int skippedPrivate;
        int skippedUnnamed;
        boolean truncated;
        String stoppedBy;
        Json.Obj settingZeekr;
        final Json.Arr rows = Json.arr();
        /** Set when the section's time ran out: later rows are dropped, so what was read can be reported safely. */
        volatile boolean frozen;

        synchronized void addRow(Json.Obj row) {
            if (!frozen) {
                rows.add(row);
            }
        }

        synchronized void freeze() {
            frozen = true;
        }
    }

    /** A property name that is only a hex number (the platform has no name for it). */
    static boolean unnamed(String name) {
        return name == null || name.isEmpty() || name.startsWith("0x");
    }

    /** Text and byte-array types: not read for properties without a name (they could hold an identifier). */
    static boolean textOrBytes(Class<?> type) {
        return type == null || type == String.class || type == Object[].class
                || (type.isArray() && (type.getComponentType() == Byte.class || type.getComponentType() == byte.class));
    }

    /** Lists the properties and reads each area once. Pure: the car and the clock are passed in. */
    static Scan scan(Backend car, GuidedSession.Clock clock, long budgetMs) {
        return scan(car, clock, budgetMs, MAX_PROPERTIES, MAX_ROW_CHARS, new Scan());
    }

    /** As above with the caps and the result object given, so a section that is cut short still has its rows. */
    static Scan scan(Backend car, GuidedSession.Clock clock, long budgetMs, int maxProperties, int maxRowChars, Scan out) {
        List<Prop> props;
        try {
            props = car.list();
        } catch (SecurityException e) {
            out.status = "denied";
            out.error = EcarxReader.describe(e);
            return out;
        } catch (Throwable t) {
            out.status = "error";
            out.error = EcarxReader.describe(t);
            return out;
        }
        if (props == null || props.isEmpty()) {
            out.reason = "the car lists no properties";
            return out;
        }
        long deadline = clock.now() + budgetMs;
        out.propertyCount = props.size();
        int rowChars = 0;
        for (int i = 0; i < props.size(); i++) {
            if (out.frozen || i >= maxProperties || rowChars > maxRowChars) {
                out.truncated = true;
                break;
            }
            Prop p = props.get(i);
            boolean unnamed = unnamed(p.name);
            Json.Obj row = Json.obj().put("id", VehicleSignals.hex(p.id)).put("name", p.name)
                    .put("type", p.type == null ? null : p.type.getSimpleName()).put("areas", p.areas.length);
            if (!unnamed) {
                out.named++;
            }
            if (!unnamed && Probes.PRIVATE_NAME.matcher(p.name).find()) {
                out.skippedPrivate++;
                out.addRow(row.put("read", false).put("why", "private-looking name"));
                continue;
            }
            if (unnamed && textOrBytes(p.type)) {
                out.skippedUnnamed++;
                out.addRow(row.put("read", false).put("why", "no name, text or bytes"));
                continue;
            }
            if (clock.now() > deadline) {
                out.stoppedBy = "time";
                out.addRow(row.put("read", false).put("why", "time"));
                continue;
            }
            Json.Obj values = Json.obj();
            for (int a = 0; a < p.areas.length && a < MAX_AREAS; a++) {
                String key = VehicleSignals.hex(p.areas[a]);
                try {
                    values.put(key, format(car.read(p, p.areas[a])));
                    out.read++;
                } catch (ReflectGate.Refusal e) {
                    values.put(key, "!gate");   // the gate refused this read: not a car permission
                    out.failed++;
                    break;   // the same lookup would be refused for the other areas
                } catch (SecurityException e) {
                    values.put(key, "!permission");
                    out.denied++;
                    break;   // the permission is per property: the other areas would be refused too
                } catch (Throwable t) {
                    values.put(key, "!" + EcarxReader.describe(t));
                    out.failed++;
                }
            }
            row.put("read", true).put("values", values);
            rowChars += row.toString().length();
            out.addRow(row);
        }
        return out;
    }

    /** A value as short text: byte arrays as their size only, other arrays as lists of at most 16 items, anything cut at 120 characters. */
    static String format(Object v) {
        String s;
        if (v == null) {
            s = "null";
        } else if (v instanceof byte[] || v instanceof Byte[]) {
            s = "byte[" + java.lang.reflect.Array.getLength(v) + "]";   // H3: bytes could hold an identifier: size only
        } else if (v.getClass().isArray()) {
            int n = java.lang.reflect.Array.getLength(v);
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < n && i < MAX_ARRAY_ITEMS; i++) {
                sb.append(i == 0 ? "" : ", ").append(java.lang.reflect.Array.get(v, i));
            }
            s = sb.append(n > MAX_ARRAY_ITEMS ? ", … " + n + " items]" : "]").toString();
        } else {
            s = String.valueOf(v);
        }
        return s.length() > MAX_VALUE_CHARS ? s.substring(0, MAX_VALUE_CHARS) + "…" : s;
    }

    /**
     * The real section: connects, scans, disconnects. Runs on its own thread with the application context and a hard
     * timeout, so a blocked {@code createCar} can't hang the checks. Never throws.
     */
    static Scan collect(final Object appContext) {
        return collect(CAR_CLASS, appContext, HARD_TIMEOUT_MS);
    }

    /** {@link #collect} for a named car class and a given hard timeout; the tests use it to cut the section short. */
    static Scan collect(final String carClassName, final Object appContext, final long hardMs) {
        final Partial part = new Partial(hardMs);
        Scan s = withTimeout(new Callable<Scan>() {
            @Override
            public Scan call() {
                return collectNow(carClassName, appContext, part);
            }
        }, hardMs, new Runnable() {
            @Override
            public void run() {
                part.freeze();
            }
        });
        return "timeout".equals(s.status) ? part.kept(s) : s;
    }

    /** What the section had read when its time ran out, so a timeout keeps it instead of reporting an empty result. */
    private static final class Partial {
        final long hardMs;
        final long startMs = System.nanoTime() / 1_000_000;
        volatile boolean frozen;
        volatile Scan main;
        volatile Scan zeekr;
        volatile Json.Obj zeekrHead;

        Partial() {
            this(HARD_TIMEOUT_MS);
        }

        Partial(long hardMs) {
            this.hardMs = hardMs;
        }

        /** Stops both scans adding rows; called the moment the time is up, before the worker is interrupted. */
        synchronized void freeze() {
            frozen = true;
            Scan m = main;
            Scan z = zeekr;
            if (m != null) {
                m.freeze();
            }
            if (z != null) {
                z.freeze();
            }
        }

        /** Hands a scan to the section; one made after the time ran out is frozen at birth, so a late worker reads nothing more. */
        synchronized Scan begin(Scan scan, boolean second, Json.Obj head) {
            if (second) {
                zeekrHead = head;
                zeekr = scan;
            } else {
                main = scan;
            }
            if (frozen) {
                scan.freeze();
            }
            return scan;
        }

        /** What the section had when time ran out, as a copy: the cut worker goes on counting in the original, which is no longer read. */
        Scan kept(Scan timeout) {
            Scan m;
            Scan z;
            Json.Obj head;
            synchronized (this) {
                m = main;
                z = zeekr;
                head = zeekrHead;
            }
            if (m == null) {
                return timeout;
            }
            Scan out = new Scan();
            synchronized (m) {
                out.propertyCount = m.propertyCount;
                out.named = m.named;
                out.read = m.read;
                out.denied = m.denied;
                out.failed = m.failed;
                out.skippedPrivate = m.skippedPrivate;
                out.skippedUnnamed = m.skippedUnnamed;
                out.stoppedBy = m.stoppedBy;
                out.reason = m.reason;
                out.rows.list.addAll(m.rows.list);
            }
            out.status = "timeout";
            out.error = timeout.error;
            out.truncated = true;
            if (z != null && head != null) {
                synchronized (z) {
                    z.stoppedBy = "time";
                    z.truncated = true;
                    out.settingZeekr = summarize(head, z);
                }
            }
            return out;
        }

        /** Milliseconds left for the setting_zeekr scan: the hard timeout less what has passed and a margin. */
        long zeekrBudgetMs() {
            long left = hardMs - Math.min(ZEEKR_MARGIN_MS, hardMs / 10) - (System.nanoTime() / 1_000_000 - startMs);
            return Math.max(0, Math.min(SCAN_BUDGET_MS, left));
        }
    }

    /** Runs {@code job} on its own daemon thread and gives up after {@code timeoutMs}, whatever it is blocked on. */
    static Scan withTimeout(Callable<Scan> job, long timeoutMs) {
        return withTimeout(job, timeoutMs, null);
    }

    /** As above; {@code onTimeout} runs first when the time is up, before the job is interrupted. */
    static Scan withTimeout(Callable<Scan> job, long timeoutMs, Runnable onTimeout) {
        ExecutorService pool = Executors.newSingleThreadExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "probe-car-properties");
                t.setDaemon(true);
                return t;
            }
        });
        Future<Scan> future = pool.submit(job);
        try {
            return future.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            if (onTimeout != null) {
                onTimeout.run();
            }
            future.cancel(true);
            Scan s = new Scan();
            s.status = "timeout";
            s.error = "no answer within " + timeoutMs + " ms";
            return s;
        } catch (Throwable t) {
            Scan s = new Scan();
            s.status = "error";
            s.error = EcarxReader.describe(t);
            return s;
        } finally {
            pool.shutdownNow();
        }
    }

    private static Scan collectNow(Object appContext) {
        return collectNow(CAR_CLASS, appContext);
    }

    /** {@link #collect} for a named car class; the tests use it to show that a refused name is "denied", not "absent". */
    static Scan collectNow(String carClassName, Object appContext) {
        return collectNow(carClassName, appContext, new Partial());
    }

    private static Scan collectNow(String carClassName, Object appContext, Partial part) {
        Object car = null;
        try {
            Class<?> carClass;
            try {
                carClass = ReflectGate.forName(carClassName);
            } catch (ClassNotFoundException | LinkageError e) {
                Scan s = new Scan();
                s.status = "absent";
                s.error = "android.car is not on this system";
                return s;
            }
            ReflectGate.Call create = find(carClass, "createCar", 1);
            if (create == null) {
                Scan s = new Scan();
                s.status = "absent";
                s.error = "no Car.createCar(Context)";
                return s;
            }
            car = call(null, create, appContext);
            if (car == null) {
                Scan s = new Scan();
                s.status = "absent";
                s.error = "Car.createCar returned null";
                return s;
            }
            Object manager = call(car, find(car.getClass(), "getCarManager", 1), PROPERTY_SERVICE);
            if (manager == null) {
                Scan s = new Scan();
                s.status = "absent";
                s.error = "no property manager";
                return s;
            }
            Scan s = part.begin(new Scan(), false, null);
            scan(new ReflectBackend(manager), new GuidedSession.Clock() {
                @Override
                public long now() {
                    return System.nanoTime() / 1_000_000;
                }
            }, SCAN_BUDGET_MS, MAX_PROPERTIES, MAX_ROW_CHARS, s);
            s.settingZeekr = probeSettingZeekr(car, part);
            return s;
        } catch (SecurityException e) {
            Scan s = new Scan();
            s.status = "denied";
            s.error = EcarxReader.describe(e);
            return s;
        } catch (Throwable t) {
            Scan s = new Scan();
            s.status = "error";
            s.error = EcarxReader.describe(t);
            return s;
        } finally {
            if (car != null) {
                try {
                    call(car, find(car.getClass(), "disconnect", 0));
                } catch (Throwable ignored) {
                    // already gone
                }
            }
        }
    }

    /** The property manager, by reflection. */
    private static final class ReflectBackend implements Backend {
        private final Object manager;
        private final java.util.Map<Integer, String> extraNames;
        private ReflectGate.Call names;

        ReflectBackend(Object manager) {
            this(manager, null);
        }

        ReflectBackend(Object manager, java.util.Map<Integer, String> extraNames) {
            this.manager = manager;
            this.extraNames = extraNames;
            try {
                names = ReflectGate.get(ReflectGate.forName(IDS_CLASS), "toString", int.class);
            } catch (ClassNotFoundException | NoSuchMethodException | LinkageError t) {
                names = null;
            }
        }

        @Override
        public List<Prop> list() throws Exception {
            List<Prop> out = new ArrayList<>();
            ReflectGate.Call getList = find(manager.getClass(), "getPropertyList", 0);
            Object configs = getList == null ? null : call(manager, getList);
            if (configs instanceof Iterable) {
                for (Object c : (Iterable<?>) configs) {
                    int id = (Integer) call(c, ReflectGate.get(c.getClass(), "getPropertyId"));
                    Object areas = call(c, ReflectGate.get(c.getClass(), "getAreaIds"));
                    Object type = call(c, ReflectGate.get(c.getClass(), "getPropertyType"));
                    String name = extraNames != null ? extraNames.get(Integer.valueOf(id)) : null;
                    if (name == null && names != null) {
                        try {
                            name = String.valueOf(call(null, names, id));
                        } catch (Throwable ignored) {
                            // unnamed
                        }
                    }
                    out.add(new Prop(id, name, type instanceof Class ? (Class<?>) type : null,
                            areas instanceof int[] ? (int[]) areas : new int[] {0}));
                }
            }
            if (out.isEmpty() && extraNames != null && extraNames.size() > 0) {
                for (java.util.Map.Entry<Integer, String> e : extraNames.entrySet()) {
                    int id = e.getKey().intValue();
                    String name = e.getValue();
                    int[] areas = LCMA_NAME.equals(name) ? new int[] {LCMA_AREA_LEFT, LCMA_AREA_RIGHT} : new int[] {0};
                    out.add(new Prop(id, name, Integer.class, areas));
                }
            }
            return out;
        }

        @Override
        public Object read(Prop p, int area) throws Exception {
            if (p.type == Boolean.class) {
                return call(manager, ReflectGate.get(manager.getClass(), "getBooleanProperty", int.class, int.class), p.id, area);
            }
            if (p.type == Integer.class) {
                return call(manager, ReflectGate.get(manager.getClass(), "getIntProperty", int.class, int.class), p.id, area);
            }
            if (p.type == Float.class) {
                return call(manager, ReflectGate.get(manager.getClass(), "getFloatProperty", int.class, int.class), p.id, area);
            }
            Object value = call(manager, ReflectGate.get(manager.getClass(), "getProperty", Class.class, int.class, int.class),
                    p.type, p.id, area);
            return value == null ? null : call(value, ReflectGate.get(value.getClass(), "getValue"));
        }
    }

    /** Diagnostic summary and full read-only property scan of the setting_zeekr manager. */
    private static Json.Obj probeSettingZeekr(Object car, Partial part) {
        Json.Obj out = Json.obj();
        try {
            Object mgr = call(car, find(car.getClass(), "getCarManager", 1), ZEEKR_SERVICE);
            if (mgr == null) {
                return out.put("status", "absent");
            }
            out.put("status", "ok").put("class", mgr.getClass().getSimpleName());
            java.util.Map<Integer, String> constNames = zeekrConstantMap(mgr.getClass());
            out.put("constantCount", constNames.size());
            int lcmaId = findConstant(mgr.getClass(), LCMA_NAME);
            out.put("lcmaFound", lcmaId != Integer.MIN_VALUE);
            if (lcmaId != Integer.MIN_VALUE) {
                out.put("lcmaId", VehicleSignals.hex(lcmaId));
                out.put("left", readSettingValue(mgr, lcmaId, LCMA_AREA_LEFT));
                out.put("right", readSettingValue(mgr, lcmaId, LCMA_AREA_RIGHT));
            }
            List<String> sigs = ReflectGate.signatures(mgr.getClass());
            Json.Arr methods = Json.arr();
            for (int i = 0; i < sigs.size() && i < 40; i++) {
                methods.add(sigs.get(i));
            }
            out.put("methodCount", sigs.size()).put("methods", methods);
            Scan zScan = part.begin(new Scan(), true, out);
            scan(new ReflectBackend(mgr, constNames), new GuidedSession.Clock() {
                @Override
                public long now() {
                    return System.nanoTime() / 1_000_000;
                }
            }, part.zeekrBudgetMs(), MAX_ZEEKR_PROPERTIES, MAX_ZEEKR_ROW_CHARS, zScan);
            synchronized (zScan) {
                // a section cut by the hard timeout has been reported already: its worker leaves that summary as it was
                return zScan.frozen ? out : summarize(out, zScan);
            }
        } catch (Throwable t) {
            return out.put("status", "error").put("error", EcarxReader.describe(t));
        }
    }

    /** The counts and rows of the setting_zeekr scan, put on its head object. */
    private static Json.Obj summarize(Json.Obj out, Scan zScan) {
        return out.put("propertyCount", zScan.propertyCount).put("named", zScan.named).put("read", zScan.read)
                .put("denied", zScan.denied).put("failed", zScan.failed)
                .put("skippedPrivate", zScan.skippedPrivate).put("skippedUnnamed", zScan.skippedUnnamed)
                .put("truncated", zScan.truncated).put("cutBy", zScan.stoppedBy).put("rows", zScan.rows);
    }

    /** Static int constant map (id -> name) from a setting_zeekr manager and its allowed supertypes. */
    static java.util.Map<Integer, String> zeekrConstantMap(Class<?> type) {
        java.util.Map<Integer, String> out = new java.util.LinkedHashMap<>();
        for (ReflectGate.IntConstant c : ReflectGate.allIntConstants(type)) {
            if (!out.containsKey(Integer.valueOf(c.value))) {
                out.put(Integer.valueOf(c.value), c.name);
            }
        }
        return out;
    }

    /** Finds a public static int constant by exact name on a car manager class; returns Integer.MIN_VALUE if absent. */
    static int findConstant(Class<?> type, String name) {
        for (ReflectGate.IntConstant c : ReflectGate.allIntConstants(type)) {
            if (name.equals(c.name)) {
                return c.value;
            }
        }
        return Integer.MIN_VALUE;
    }

    /** Reads one (propertyId, area) value from a setting_zeekr manager using public read-only getters only. */
    static String readSettingValue(Object mgr, int propId, int area) {
        try {
            ReflectGate.Call getInt = find(mgr.getClass(), "getIntProperty", 2);
            if (getInt != null) {
                Object v = call(mgr, getInt, Integer.valueOf(propId), Integer.valueOf(area));
                return renderSettingValue(v);
            }
            ReflectGate.Call getProp = find(mgr.getClass(), "getProperty", 3);
            if (getProp != null) {
                Object pv = call(mgr, getProp, Integer.class, Integer.valueOf(propId), Integer.valueOf(area));
                if (pv == null) {
                    return CarSensors.ERROR;
                }
                Object v = call(pv, find(pv.getClass(), "getValue", 0));
                return renderSettingValue(v);
            }
            ReflectGate.Call getBool = find(mgr.getClass(), "getBooleanProperty", 2);
            if (getBool != null) {
                Object v = call(mgr, getBool, Integer.valueOf(propId), Integer.valueOf(area));
                return renderSettingValue(v);
            }
            return CarSensors.ABSENT;
        } catch (ReflectGate.Refusal e) {
            return CarSensors.GATE;
        } catch (Throwable t) {
            return CarSensors.ERROR;
        }
    }

    /** Reads one float (propertyId, area) from a setting_zeekr manager with the public getFloatProperty only; the value keeps its decimals. */
    static String readSettingFloat(Object mgr, int propId, int area) {
        try {
            ReflectGate.Call getFloat = find(mgr.getClass(), "getFloatProperty", 2);
            if (getFloat == null) {
                return CarSensors.ABSENT;
            }
            Object v = call(mgr, getFloat, Integer.valueOf(propId), Integer.valueOf(area));
            return v instanceof Number ? String.valueOf(v) : CarSensors.ERROR;
        } catch (ReflectGate.Refusal e) {
            return CarSensors.GATE;
        } catch (Throwable t) {
            return CarSensors.ERROR;
        }
    }

    private static String renderSettingValue(Object v) {
        if (v instanceof Boolean) {
            return ((Boolean) v).booleanValue() ? "1" : "0";
        }
        if (v instanceof Number) {
            return String.valueOf(((Number) v).intValue());
        }
        return v == null ? CarSensors.ERROR : String.valueOf(v);
    }

    /**
     * Live read-only reader for the Zeekr 7X side-mirror blind-spot lamp ({@code ID_SETTING_FUNC_LCMA_INDCN_DATA}, areas 0x1 left / 0x4 right)
     * through {@code android.car.Car}'s {@code setting_zeekr} manager (facts credited to dts88/zeekr-shortcut-car PR #174 and
     * kitnipanz/7xdash-companion). Getters only; connects through {@link ReflectGate}.
     */
    static final class SettingZeekr {
        private volatile Object car;
        private volatile Object manager;
        private volatile int lcmaId = Integer.MIN_VALUE;
        private volatile boolean connected;

        boolean connected() {
            return connected && manager != null && lcmaId != Integer.MIN_VALUE;
        }

        synchronized String connect(String carClassName, Object appContext) {
            disconnect();
            try {
                Class<?> carClass = ReflectGate.forName(carClassName);
                final SettingZeekr self = this;
                Object c = ReflectGate.Listening.connectCar(carClass, appContext, new Runnable() {
                    @Override
                    public void run() {
                        self.attach();
                    }
                }, new Runnable() {
                    @Override
                    public void run() {
                        self.manager = null;
                        self.lcmaId = Integer.MIN_VALUE;
                        self.connected = false;
                    }
                });
                if (c == null) {
                    return "class not found: createCar returned null";
                }
                car = c;
                if (!connected) {
                    attach();
                }
                return connected() ? "ok" : "error: no LCMA on zeekr service";
            } catch (ClassNotFoundException e) {
                return "class not found: " + EcarxReader.describe(e);
            } catch (ReflectGate.Refusal e) {
                return "error: Refusal: " + EcarxReader.describe(e);
            } catch (Throwable t) {
                return "error: " + EcarxReader.describe(t);
            }
        }

        private synchronized void attach() {
            Object c = car;
            if (c == null) {
                return;
            }
            try {
                Object mgr = call(c, find(c.getClass(), "getCarManager", 1), ZEEKR_SERVICE);
                if (mgr == null) {
                    manager = null;
                    lcmaId = Integer.MIN_VALUE;
                    connected = false;
                    return;
                }
                int id = findConstant(mgr.getClass(), LCMA_NAME);
                manager = mgr;
                lcmaId = id;
                connected = id != Integer.MIN_VALUE;
            } catch (Throwable t) {
                manager = null;
                lcmaId = Integer.MIN_VALUE;
                connected = false;
            }
        }

        /** True once the manager is attached, whether or not the blind-spot id exists on it. */
        boolean managerUp() {
            return manager != null;
        }

        /** One Trip 2 value as text: a float with its decimals, or an int. */
        String readTrip(int propId, int area, boolean asFloat) {
            Object mgr = manager;
            if (mgr == null) {
                return CarSensors.ERROR;
            }
            return asFloat ? readSettingFloat(mgr, propId, area) : readSettingValue(mgr, propId, area);
        }

        String readSide(boolean left) {
            Object mgr = manager;
            int id = lcmaId;
            if (mgr == null || id == Integer.MIN_VALUE) {
                return CarSensors.ERROR;
            }
            return readSettingValue(mgr, id, left ? LCMA_AREA_LEFT : LCMA_AREA_RIGHT);
        }

        synchronized void disconnect() {
            Object c = car;
            car = null;
            manager = null;
            lcmaId = Integer.MIN_VALUE;
            connected = false;
            if (c != null) {
                try {
                    call(c, find(c.getClass(), "disconnect", 0));
                } catch (Throwable ignored) {
                    // already gone
                }
            }
        }
    }

    /** Whether a setting_zeekr property name is high-priority for 1 Hz polling (navigation, HUD, speed limit, blind spot, ADAS). */
    static boolean zeekrFastName(String name) {
        if (name == null) {
            return false;
        }
        String u = name.toUpperCase(java.util.Locale.US);
        return u.contains("NAV") || u.contains("HUD") || u.contains("SPEED") || u.contains("LIMIT")
                || u.contains("SIGN") || u.contains("TSR") || u.contains("ISLI") || u.contains("SLIF")
                || u.contains("LCMA") || u.contains("BSD") || u.contains("BSM") || u.contains("BLIND")
                || u.contains("ADAS");
    }

    /** Read-only live poller + callback bridge over setting_zeekr for Raw capture. */
    static RawCapture.ExtraPoller zeekrRawPoller(final Object appContext, final RawForm form) {
        return zeekrRawPoller(CAR_CLASS, appContext, form);
    }

    static RawCapture.ExtraPoller zeekrRawPoller(final String carClassName, final Object appContext, final RawForm form) {
        return new ZeekrRawPoller(carClassName, appContext, form);
    }

    private static final class ZeekrEntry {
        final Prop prop;
        final int area;
        final String key;
        final boolean fast;
        final boolean unnamed;

        ZeekrEntry(Prop prop, int area, String key, boolean fast, boolean unnamed) {
            this.prop = prop;
            this.area = area;
            this.key = key;
            this.fast = fast;
            this.unnamed = unnamed;
        }
    }

    private static final class ZeekrRawPoller implements RawCapture.ExtraPoller {
        private static final int MAX_ENTRIES = 1200;
        private static final int MAX_FAST_PER_SLOT = 64;
        private static final int MAX_NAMES_IN_HEADER = 300;
        private final String carClassName;
        private final Object appContext;
        private final RawForm form;
        private Object car;
        private ReflectBackend backend;
        private final List<ZeekrEntry> entries = new ArrayList<>();
        private final List<ZeekrEntry> fastEntries = new ArrayList<>();
        private int bulkCursor;
        private int fastCursor;

        ZeekrRawPoller(String carClassName, Object appContext, RawForm form) {
            this.carClassName = carClassName;
            this.appContext = appContext;
            this.form = form;
        }

        @Override
        public synchronized String start(ReflectGate.Listening.Sink pushSink) {
            Json.Obj out = Json.obj();
            try {
                Class<?> carClass = ReflectGate.forName(carClassName);
                Object c = ReflectGate.Listening.connectCar(carClass, appContext, null, null);
                if (c == null) {
                    return out.put("status", "absent").toString();
                }
                car = c;
                Object mgr = call(c, find(c.getClass(), "getCarManager", 1), ZEEKR_SERVICE);
                if (mgr == null) {
                    return out.put("status", "absent").toString();
                }
                out.put("status", "ok").put("class", mgr.getClass().getSimpleName());
                java.util.Map<Integer, String> constNames = zeekrConstantMap(mgr.getClass());
                out.put("constantCount", constNames.size());
                backend = new ReflectBackend(mgr, constNames);
                List<Prop> props = backend.list();
                int skippedPrivate = 0;
                int skippedUnnamed = 0;
                Json.Obj namesMap = Json.obj();
                int namesAdded = 0;
                for (int i = 0; i < props.size() && entries.size() < MAX_ENTRIES; i++) {
                    Prop p = props.get(i);
                    boolean isUnnamed = unnamed(p.name);
                    if (!isUnnamed && Probes.PRIVATE_NAME.matcher(p.name).find()) {
                        skippedPrivate++;
                        continue;
                    }
                    if (isUnnamed && textOrBytes(p.type)) {
                        skippedUnnamed++;
                        continue;
                    }
                    if (!isUnnamed && namesAdded < MAX_NAMES_IN_HEADER) {
                        namesMap.put(VehicleSignals.hex(p.id), p.name);
                        namesAdded++;
                    }
                    boolean fast = !isUnnamed && zeekrFastName(p.name);
                    for (int a = 0; a < p.areas.length && a < MAX_AREAS && entries.size() < MAX_ENTRIES; a++) {
                        int area = p.areas[a];
                        String key = "zeekr:" + VehicleSignals.hex(p.id) + "@" + VehicleSignals.hex(area);
                        ZeekrEntry e = new ZeekrEntry(p, area, key, fast, isUnnamed);
                        entries.add(e);
                        if (fast) {
                            fastEntries.add(e);
                        }
                    }
                }
                out.put("propertyCount", props.size()).put("entryCount", entries.size())
                        .put("fastCount", fastEntries.size()).put("skippedPrivate", skippedPrivate)
                        .put("skippedUnnamed", skippedUnnamed)
                        .put("names", namesMap);
                return out.toString();
            } catch (Throwable t) {
                return out.put("status", "error").put("error", EcarxReader.describe(t)).toString();
            }
        }

        @Override
        public void pollFast(RawCapture.ExtraObserver out) {
            ReflectBackend b = backend;
            int n = fastEntries.size();
            if (b == null || n == 0) {
                return;
            }
            int count = Math.min(n, MAX_FAST_PER_SLOT);
            for (int i = 0; i < count; i++) {
                ZeekrEntry e = fastEntries.get(fastCursor);
                fastCursor = (fastCursor + 1) % n;
                readEntry(b, e, out);
            }
        }

        @Override
        public void pollBulk(int maxReads, RawCapture.ExtraObserver out) {
            ReflectBackend b = backend;
            int n = entries.size();
            if (b == null || n == 0) {
                return;
            }
            int count = Math.min(n, maxReads);
            for (int i = 0; i < count; i++) {
                ZeekrEntry e = entries.get(bulkCursor);
                bulkCursor = (bulkCursor + 1) % n;
                readEntry(b, e, out);
            }
        }

        private void readEntry(ReflectBackend b, ZeekrEntry e, RawCapture.ExtraObserver out) {
            try {
                Object val = b.read(e.prop, e.area);
                out.onRead(e.key, form.of(val, e.unnamed, e.prop.id), e.fast, true);
            } catch (ReflectGate.Refusal r) {
                throw r;
            } catch (Throwable t) {
                String msg = EcarxReader.describe(t);
                out.onRead(e.key, "!" + (msg.length() > 160 ? msg.substring(0, 160) : msg), e.fast, false);
            }
        }

        @Override
        public synchronized void stop() {
            backend = null;
            entries.clear();
            fastEntries.clear();
            Object c = car;
            car = null;
            if (c != null) {
                try {
                    call(c, find(c.getClass(), "disconnect", 0));
                } catch (Throwable ignored) {
                    // already gone
                }
            }
        }
    }

    private static ReflectGate.Call find(Class<?> type, String name, int params) {
        return ReflectGate.find(type, name, params);
    }

    /** The single invocation point: every call is checked again in {@link ReflectGate}. */
    static Object call(Object target, ReflectGate.Call method, Object... args) throws Exception {
        if (method == null) {
            throw new NoSuchMethodException("method not found");
        }
        return method.run(target, args);
    }
}
