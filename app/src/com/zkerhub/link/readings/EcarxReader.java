package com.zkerhub.link.readings;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Read-only access to the ECARX vehicle API ({@code com.ecarx.xui.adaptapi.car.Car}, on the head unit's boot class
 * path). PLAN.md §2.1 rule 5: reads only.
 *
 * <p>Every call goes through {@link #call} and so through {@link ReflectGate}, which refuses any method not on
 * {@link #ALLOWED}, and anything that looks like a write, a request, a control or a listener registration
 * ({@link #FORBIDDEN}), even if someone adds it to the allow-list by mistake. {@code ProbeTests} and the class gate fail
 * the build if another class calls {@code invoke} or names a write method.</p>
 *
 * <p>This class registers no listeners. Watching is done by polling these getters, which cost well under a millisecond each on the 7X
 * per the reference project. The raw-capture step's read-only listeners (DECISIONS PA2) go through {@link ReflectGate#listenMethod},
 * built by {@code RawListen}; they are inert after they are closed, so a listener that cannot be removed does no harm.</p>
 *
 * <p>Pure Java: the context is passed as {@code Object}, so the allow-list is unit tested on the JVM.</p>
 */
public final class EcarxReader {
    public static final String CAR_CLASS = "com.ecarx.xui.adaptapi.car.Car";

    /** The only methods this class will ever invoke. All are getters, support queries or the factory. */
    static final Set<String> ALLOWED = ReflectGate.ECARX_ALLOWED;

    /** Refused even if listed above. */
    static final Pattern FORBIDDEN = ReflectGate.ECARX_FORBIDDEN;

    /** Global zone used by the float "customize" charging values (zee-power-toys, Zeekr 001; unverified on 7X). */
    public static final int ZONE_GLOBAL = 0x80000000;

    public static boolean isAllowed(String methodName) {
        return ReflectGate.ecarxAllowed(methodName);
    }

    private Object car;
    private Object function;
    private Object sensor;
    private Object carInfo;
    private String carInfoNote;
    private String status = "not connected";
    private long connectMs = -1;
    /** The one lock every read takes: the sweep's thread and a step's poll thread never call the car at the same time. */
    private final Object lock = new Object();

    /** Connects once. Returns a short status text; the reader is usable only when it returns "connected". */
    public String connect(Object context) {
        return connect(CAR_CLASS, context);
    }

    /** {@link #connect(Object)} for a named car class; the tests use it to show that a refused name is an error, not "absent". */
    String connect(String carClassName, Object context) {
        long start = System.nanoTime();
        try {
            Class<?> carClass = ReflectGate.forName(carClassName);
            ReflectGate.Call create = ReflectGate.find(carClass, "create", 1);
            if (create == null) {
                status = "no Car.create(Context)";
                return status;
            }
            car = call(null, create, context);
            if (car == null) {
                status = "Car.create returned null";
                return status;
            }
            function = callNoArgs(car, "getICarFunction");
            sensor = callNoArgs(car, "getSensorManager");
            status = function == null && sensor == null ? "no function or sensor interface" : "connected";
        } catch (ClassNotFoundException e) {
            status = "class not found (not an ECARX head unit)";
        } catch (Throwable t) {
            status = "error: " + describe(t);
        } finally {
            connectMs = (System.nanoTime() - start) / 1_000_000;
        }
        return status;
    }

    public boolean connected() {
        return "connected".equals(status);
    }

    public String status() {
        return status;
    }

    public long connectMs() {
        return connectMs;
    }

    public Object carObject() {
        return car;
    }

    public Object functionObject() {
        return function;
    }

    public Object sensorObject() {
        return sensor;
    }

    /**
     * The car info manager ({@code getCarInfoManager()} of the car), asked for on first use and kept; null when the car has none or the call failed
     * ({@link #carInfoNote} says which). Never throws.
     */
    public Object carInfoObject() {
        synchronized (lock) {
            if (carInfo == null && car != null) {
                try {
                    carInfo = callNoArgs(car, "getCarInfoManager");
                    carInfoNote = carInfo == null ? "no such method" : null;
                } catch (Throwable t) {
                    carInfoNote = describe(t);
                }
            }
            return carInfo;
        }
    }

    /** Why {@link #carInfoObject} is null, or null when it is not. */
    public String carInfoNote() {
        return carInfoNote;
    }

    /** {@code getCarInfoFloat(id)} of the car info manager; a missing manager or getter is stated in the reading's error. */
    public Reading carInfoFloat(int id) {
        Object manager = carInfoObject();
        if (manager == null) {
            return new Reading(null, "car info manager unavailable" + (carInfoNote == null ? "" : ": " + carInfoNote), 0);
        }
        return read(manager, "getCarInfoFloat", new Class<?>[] {int.class}, id);
    }

    /** The lock every read takes (the raw capture's listener calls take it too). */
    Object lock() {
        return lock;
    }

    /** {@code getFunctionValue(id)}. */
    public Reading function(int id) {
        return read(function, "getFunctionValue", new Class<?>[] {int.class}, id);
    }

    /** {@code getFunctionValue(id, zone)}. */
    public Reading functionZone(int id, int zone) {
        return read(function, "getFunctionValue", new Class<?>[] {int.class, int.class}, id, zone);
    }

    /** {@code getCustomizeFunctionValue(id, zone)} (float values such as live charge current). */
    public Reading customize(int id, int zone) {
        return read(function, "getCustomizeFunctionValue", new Class<?>[] {int.class, int.class}, id, zone);
    }

    /** {@code getCustomizeFunctionValue(id)} (the one-argument overload). */
    public Reading customize1(int id) {
        return read(function, "getCustomizeFunctionValue", new Class<?>[] {int.class}, id);
    }

    /** {@code getSupportedFunctionValue(id)}. */
    public Reading supportedValue(int id) {
        return read(function, "getSupportedFunctionValue", new Class<?>[] {int.class}, id);
    }

    /** {@code getSupportedFunctionValue(id, zone)}. */
    public Reading supportedValueZone(int id, int zone) {
        return read(function, "getSupportedFunctionValue", new Class<?>[] {int.class, int.class}, id, zone);
    }

    /** {@code getBytesFunctionValue(id, zone)}. */
    public Reading bytes(int id, int zone) {
        return read(function, "getBytesFunctionValue", new Class<?>[] {int.class, int.class}, id, zone);
    }

    /** {@code getSensorArrayData(id)}. */
    public Reading sensorArray(int id) {
        return read(sensor, "getSensorArrayData", new Class<?>[] {int.class}, id);
    }

    /** {@code getSensorGroupLatestValue(group)}. */
    public Reading sensorGroup(int group) {
        return read(sensor, "getSensorGroupLatestValue", new Class<?>[] {int.class}, group);
    }

    /** {@code getMountAngle()}. */
    public Reading mountAngle() {
        return read(sensor, "getMountAngle", new Class<?>[0]);
    }

    /** {@code isFunctionSupported(id, zone)}. */
    public Reading functionSupportedZone(int id, int zone) {
        return read(function, "isFunctionSupported", new Class<?>[] {int.class, int.class}, id, zone);
    }

    /** {@code getSensorEvent(id)} (discrete sensors such as gear). */
    public Reading sensorEvent(int id) {
        return read(sensor, "getSensorEvent", new Class<?>[] {int.class}, id);
    }

    /** {@code getSensorLatestValue(id)} (continuous sensors such as speed). */
    public Reading sensorValue(int id) {
        return read(sensor, "getSensorLatestValue", new Class<?>[] {int.class}, id);
    }

    /** {@code isFunctionSupported(id)}: the car's own answer, as text (a status name or a boolean, depending on firmware). */
    public Reading functionSupported(int id) {
        return read(function, "isFunctionSupported", new Class<?>[] {int.class}, id);
    }

    /** {@code isSensorSupported(id)}. */
    public Reading sensorSupported(int id) {
        return read(sensor, "isSensorSupported", new Class<?>[] {int.class}, id);
    }

    /** {@code getSupportedFunctionZones(id)}: the zones a function has (empty when it has none or on any error). */
    public int[] functionZones(int id) {
        return functionZoneAnswer(id).zones;
    }

    /** What {@code getSupportedFunctionZones} really answered: the zones, the type it returned, or the error (never "no zones" for a failure). */
    static final class ZoneAnswer {
        final int[] zones;
        /** The returned type's simple name, or null when it returned null or threw. */
        final String rawType;
        final String error;

        ZoneAnswer(int[] zones, String rawType, String error) {
            this.zones = zones;
            this.rawType = rawType;
            this.error = error;
        }
    }

    ZoneAnswer functionZoneAnswer(int id) {
        if (function == null) {
            return new ZoneAnswer(new int[0], null, "interface unavailable");
        }
        synchronized (lock) {
            try {
                Object v = call(function, ReflectGate.get(function.getClass(), "getSupportedFunctionZones", int.class), id);
                String type = v == null ? null : v.getClass().getSimpleName();
                if (v instanceof int[]) {
                    return new ZoneAnswer((int[]) v, type, null);
                }
                if (v instanceof java.util.Collection) {
                    java.util.Collection<?> c = (java.util.Collection<?>) v;
                    int[] out = new int[c.size()];
                    int i = 0;
                    for (Object o : c) {
                        out[i++] = o instanceof Number ? ((Number) o).intValue() : 0;
                    }
                    return new ZoneAnswer(out, type, null);
                }
                return new ZoneAnswer(new int[0], type, null);
            } catch (ReflectGate.Refusal e) {
                throw e;   // a refusal by the gate is not "no zones"; the car's own SecurityException is
            } catch (NoSuchMethodException e) {
                return new ZoneAnswer(new int[0], null, "no such method");
            } catch (Throwable t) {
                return new ZoneAnswer(new int[0], null, describe(t));
            }
        }
    }

    /** Class names the car_signal discovery asks about (the Cityray's, unverified on the 7X). */
    static final String[] SIGNAL_CLASSES = {"ecarx.car.ECarXCar", "ecarx.car.hardware.signal.CarSignalManager",
            "ecarx.car.hardware.signal.SignalFilter", "ecarx.car.hardware.signal.SignalId", "ecarx.car.hardware.signal.ISignal"};
    /** Signal names read once the route exists: speed, gear, turn signals, signs, limits, navigation, charge. */
    static final Pattern SIGNAL_TOKENS = Pattern.compile("SPD|GEAR|PTGEAR|TURN|INDCR|SIGN|TSR|LIM|NAV|CHRG|SOC");
    static final int MAX_SIGNAL_READS = 200;
    static final int MAX_SIGNAL_CHARS = 200_000;

    /**
     * The car_signal discovery of the raw capture (lead 1): which {@code ecarx.car.} classes exist, their methods and int constants, and
     * a route attempt through a public no-argument {@code getECarXCar} of the car, sensor or function object, then
     * {@code getCarManager("car_signal")} and reads of the signals the tokens name. Reads only; no callback is registered (DECISIONS
     * PA3 OP2). Every error is recorded as it comes, a refusal included.
     */
    String signalDiscovery(String[] classNames, List<String> more, RawForm form) {
        Json.Obj o = Json.obj();
        Json.Obj present = Json.obj();
        List<Class<?>> found = new ArrayList<>();
        java.util.Set<String> names = new java.util.LinkedHashSet<>(java.util.Arrays.asList(classNames));
        for (String m : more) {
            if (m.startsWith(ReflectGate.SIGNAL_PREFIX)) {
                names.add(m);
            }
        }
        for (String name : names) {
            try {
                boolean has = ReflectGate.exists(name);
                present.put(name, has);
                if (has) {
                    found.add(ReflectGate.load(name));
                }
            } catch (ReflectGate.Refusal e) {
                present.put(name, "refused");
            } catch (Throwable t) {
                present.put(name, "error: " + describe(t));
            }
        }
        o.put("classes", present);
        if (found.isEmpty()) {
            return o.put("status", "absent").toString();
        }
        o.put("status", "present");
        Json.Obj detail = Json.obj();
        List<Object[]> signals = new ArrayList<>();
        int chars = 0;
        for (Class<?> c : found) {
            Json.Arr methods = Json.arr();
            for (String sig : ReflectGate.signatures(c)) {
                methods.add(sig);
                chars += sig.length() + 3;
            }
            Json.Obj consts = Json.obj();
            for (ReflectGate.IntConstant k : ReflectGate.intConstants(c)) {
                if (chars > MAX_SIGNAL_CHARS) {
                    detail.put("truncated", true);
                    break;
                }
                consts.put(k.name, VehicleSignals.hex(k.value));
                chars += k.name.length() + 16;
                if (SIGNAL_TOKENS.matcher(k.name).find() && !Probes.isPrivateConstant(k.name) && signals.size() < MAX_SIGNAL_READS) {
                    signals.add(new Object[] {k.name, k.value});
                }
            }
            detail.put(c.getName(), Json.obj().put("methods", methods).put("constants", consts));
        }
        o.put("detail", detail);
        Json.Obj route = Json.obj();
        Object manager = null;
        Object[] holders = {car, sensor, function};
        String[] holderNames = {"car", "sensor", "function"};
        for (int i = 0; i < holders.length && manager == null; i++) {
            if (holders[i] == null) {
                continue;
            }
            try {
                ReflectGate.Call get = ReflectGate.find(holders[i].getClass(), "getECarXCar", 0);
                if (get == null) {
                    route.put(holderNames[i], "no getECarXCar");
                    continue;
                }
                Object ecx;
                synchronized (lock) {
                    ecx = call(holders[i], get);
                }
                route.put(holderNames[i], ecx == null ? "getECarXCar returned null" : "getECarXCar ok");
                ReflectGate.Call cm = ecx == null ? null : ReflectGate.find(ecx.getClass(), "getCarManager", 1);
                if (cm != null) {
                    synchronized (lock) {
                        manager = call(ecx, cm, ReflectGate.SIGNAL_SERVICE);
                    }
                    route.put("manager", manager == null ? "getCarManager returned null" : manager.getClass().getName());
                }
            } catch (ReflectGate.Refusal e) {
                route.put(holderNames[i], "refused: " + describe(e));
            } catch (Throwable t) {
                route.put(holderNames[i], "threw: " + describe(t));
            }
        }
        o.put("route", route);
        Json.Obj reads = Json.obj();
        if (manager != null) {
            for (Object[] sig : signals) {
                int id = (Integer) sig[1];
                String key = sig[0] + "=" + VehicleSignals.hex(id);
                try {
                    synchronized (lock) {
                        ReflectGate.Call isFloat = ReflectGate.find(manager.getClass(), "isFloatSignal", 1);
                        Object f = isFloat == null ? null : call(manager, isFloat, id);
                        reads.put(key + " isFloat", form.of(f, false, id));
                        boolean asFloat = f != null && f.getClass() == Boolean.class && (Boolean) f;
                        ReflectGate.Call get = ReflectGate.find(manager.getClass(), asFloat ? "getFloatSignalValue" : "getSignalValue", 1);
                        reads.put(key, get == null ? "no getter" : form.of(call(manager, get, id), false, id));
                    }
                } catch (ReflectGate.Refusal e) {
                    reads.put(key, "refused: " + describe(e));
                } catch (Throwable t) {
                    reads.put(key, "!" + describe(t));
                }
            }
        }
        return o.put("reads", reads).put("note", "reads before a registered callback may fail on the Cityray: that is a finding").toString();
    }

    /**
     * Whether a support answer means "this car has it". Firmware answers with a boolean or a FunctionStatus name;
     * anything that says not available, not supported, false or error counts as no.
     */
    public static boolean saysSupported(Reading r) {
        if (r == null || !r.ok() || r.value == null) {
            return false;
        }
        String v = r.value.trim().toLowerCase(java.util.Locale.US).replace("_", "");
        return !(v.isEmpty() || v.equals("false") || v.equals("null") || v.contains("notavailable") || v.contains("unsupported")
                || v.contains("notsupport") || v.contains("error"));
    }

    /** One read: the value as text, or the reason there is none. Never throws. */
    public static final class Reading {
        public final String value;
        public final String error;
        public final long micros;
        /** The object the car returned, for the raw form; held only until the read is rendered. Null on a failure. */
        final Object raw;

        Reading(String value, String error, long micros) {
            this(value, error, micros, null);
        }

        Reading(String value, String error, long micros, Object raw) {
            this.value = value;
            this.error = error;
            this.micros = micros;
            this.raw = raw;
        }

        public boolean ok() {
            return error == null;
        }

        /** Value, or "!" + error, for change detection and display. */
        public String text() {
            return error == null ? value : "!" + error;
        }
    }

    private Reading read(Object target, String name, Class<?>[] types, Object... args) {
        long start = System.nanoTime();
        if (target == null) {
            return new Reading(null, "interface unavailable", 0);
        }
        synchronized (lock) {
            try {
                ReflectGate.Call m = ReflectGate.get(target.getClass(), name, types);
                Object v = call(target, m, args);
                return new Reading(String.valueOf(v), null, (System.nanoTime() - start) / 1000, v);
            } catch (NoSuchMethodException e) {
                return new Reading(null, "no such method", (System.nanoTime() - start) / 1000);
            } catch (Throwable t) {
                return new Reading(null, describe(t), (System.nanoTime() - start) / 1000);
            }
        }
    }

    private Object callNoArgs(Object target, String name) throws Exception {
        try {
            return call(target, ReflectGate.get(target.getClass(), name));
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    /** The single invocation point: every call is checked again in {@link ReflectGate}. */
    static Object call(Object target, ReflectGate.Call method, Object... args) throws Exception {
        return method.run(target, args);
    }

    static String describe(Throwable t) {
        String msg = t.getMessage();
        String text = t.getClass().getSimpleName() + (msg == null ? "" : ": " + msg);
        return text.length() > 160 ? text.substring(0, 160) : text;
    }
}
