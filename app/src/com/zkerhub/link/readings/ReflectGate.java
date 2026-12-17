package com.zkerhub.link.readings;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The one class in the probe that does reflection (DECISIONS S44, S45). {@code ClassGate} fails the build if any other probe
 * class refers to {@code Class.forName}, {@code getMethod(s)}, {@code Method}, {@code Field} or a class loader, and keys the
 * exemption to this class's name and SourceFile.
 *
 * <p>Classes: only {@code android.car.} and {@code com.ecarx.} names load (the prefix ends on a package boundary), plus
 * {@code StubService} for an exists check. Methods: the declaring class must be one of those, the name must be on that prefix's
 * allow-list and not write-like, and {@code getCarManager} takes only {@code "property"}. All of it is checked on every
 * invoke, so a Method found some other way is still refused. A refusal throws {@link SecurityException}; it is never a
 * "not found". Callers cannot pass a class loader.</p>
 *
 * <p>Raw capture (DECISIONS PA2, PA3): the nested {@link Listening} registers read-only listeners (five exact signatures, a Proxy built
 * only there, arguments limited to ints and its own listeners), and the {@code ecarx.car.} package (the car_signal route) may be
 * looked at and read through {@code CAR_SIGNAL_ALLOWED}, never listened to.</p>
 *
 * <p>Pure Java, so the rules run on the JVM against fake classes in the same packages.</p>
 */
final class ReflectGate {
    static final String CAR_PREFIX = "android.car.";
    static final String ECARX_PREFIX = "com.ecarx.";
    /** Only for the car_signal discovery (raw capture): the route to the signal manager, read-only. */
    static final String SIGNAL_PREFIX = "ecarx.car.";
    static final String STUB_SERVICE = "com.vlite.sdk.proxy.StubService";
    static final String PROPERTY_SERVICE = "property";

    /** The only ECARX methods ever invoked. All are getters, support queries or the factory. */
    static final Set<String> ECARX_ALLOWED = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "create", "getICarFunction", "getSensorManager",
            "getFunctionValue", "getCustomizeFunctionValue", "getSensorEvent", "getSensorLatestValue",
            // Support queries: which IDs this car has, and which zones (doors, seats) a function has
            "isFunctionSupported", "isSensorSupported", "getSupportedFunctionZones",
            // Raw capture: more getters of the same two objects, and the look for the car_signal route (reads only)
            "getSupportedFunctionValue", "getBytesFunctionValue", "getSensorArrayData", "getSensorGroupLatestValue", "getMountAngle",
            "getECarXCar",
            // DimInteraction read-only getters (HUD/DIM navigation & display mode discovery)
            "getDimMenuInteraction", "getNaviInteraction", "getVendorInteraction", "getMediaInteraction",
            "getNaviMode", "getMenuTab", "getCurrentTab", "getDimDisplayMode", "getDisplayMode", "getCurrentMode",
            "getNaviStatus", "getNavigationStatus", "isNavigating", "getSupportedMenuTab",
            "getProjectionScreenInfo", "getExtensionInfo", "getTheme", "getSwitchMode", "getClusterDisplayState",
            "getDimDisplayCardItem", "getShowPresentationOption",
            // The car info manager (CP32): the manager itself and its float getter (the getter's name is a guess)
            "getCarInfoManager", "getCarInfoFloat")));

    /** The only methods invoked on the car_signal route: declared by an ecarx.car. type. */
    static final Set<String> CAR_SIGNAL_ALLOWED = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "getECarXCar", "getCarManager", "isFloatSignal", "getSignalValue", "getFloatSignalValue")));
    static final String SIGNAL_SERVICE = "car_signal";

    /** Refused even if listed above. */
    static final Pattern ECARX_FORBIDDEN = Pattern.compile(
            "(?i)^(set|request|control|register|unregister|add|remove|start|stop|open|close|write|reset|clear|send|"
                    + "notify|enable|disable|trigger|apply|update|put|delete|execute|perform|call)");

    /** The only android.car methods ever invoked. */
    static final Set<String> CAR_ALLOWED = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "createCar", "getCarManager", "disconnect", "getPropertyList", "getPropertyId", "getAreaIds",
            "getPropertyType", "getProperty", "getIntProperty", "getFloatProperty", "getBooleanProperty", "getValue",
            "toString")));

    /** Refused even if listed above. */
    static final Pattern CAR_FORBIDDEN = Pattern.compile(
            "(?i)^(set|request|control|register|unregister|subscribe|add|remove|start|stop|open|close|write|reset|clear|"
                    + "send|notify|enable|disable|trigger|apply|update|put|delete|execute|perform|call)");

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.$]+");

    private ReflectGate() {
    }

    /** The gate's own refusal. A SecurityException thrown by the car is a different thing and is not this type. */
    static final class Refusal extends SecurityException {
        private static final long serialVersionUID = 1L;

        Refusal(String message) {
            super(message);
        }
    }

    static boolean ecarxAllowed(String methodName) {
        return methodName != null && ECARX_ALLOWED.contains(methodName) && !ECARX_FORBIDDEN.matcher(methodName).find();
    }

    static boolean signalCallAllowed(String methodName) {
        return methodName != null && CAR_SIGNAL_ALLOWED.contains(methodName) && !ECARX_FORBIDDEN.matcher(methodName).find();
    }

    static boolean carAllowed(String methodName) {
        return methodName != null && CAR_ALLOWED.contains(methodName) && !CAR_FORBIDDEN.matcher(methodName).find();
    }

    /** A class the probe may load: an exact prefix ending on a package boundary, then plain name characters (no arrays). */
    static boolean nameAllowed(String name) {
        return name != null && (name.startsWith(CAR_PREFIX) || name.startsWith(ECARX_PREFIX)) && NAME.matcher(name).matches();
    }

    /** An ecarx.car. class (the signal manager's package): asked about, loaded without initialising and read, never listened to. */
    static boolean signalNameAllowed(String name) {
        return name != null && name.startsWith(SIGNAL_PREFIX) && NAME.matcher(name).matches();
    }

    private static boolean anyAllowed(String name) {
        return nameAllowed(name) || signalNameAllowed(name);
    }

    private static String refuse(String name) {
        return "ReflectGate refuses " + name;
    }

    /** Loads and initialises an android.car or com.ecarx class. */
    static Class<?> forName(String name) throws ClassNotFoundException {
        if (!nameAllowed(name)) {
            throw new Refusal(refuse(name));
        }
        return Class.forName(name);
    }

    /** Loads without running the class's static initialiser (the catalogue reads interface constants only). */
    static Class<?> load(String name) throws ClassNotFoundException {
        if (!anyAllowed(name)) {
            throw new Refusal(refuse(name));
        }
        return Class.forName(name, false, ReflectGate.class.getClassLoader());
    }

    /** Whether the class is on the system. Only an android.car or com.ecarx name, or StubService, may be asked about. */
    static boolean exists(String name) {
        if (!anyAllowed(name) && !STUB_SERVICE.equals(name)) {
            throw new Refusal(refuse(name));
        }
        try {
            Class.forName(name, false, ReflectGate.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    /** A method that passed the class rules at lookup. {@link #run} checks the name rules again on every call. */
    static final class Call {
        private final Method method;

        private Call(Method method) {
            this.method = method;
        }

        /** The single invocation point. */
        Object run(Object target, Object... args) throws Exception {
            String name = method.getName();
            String declaring = method.getDeclaringClass().getName();
            boolean signal = signalNameAllowed(declaring);
            boolean ok = signal ? signalCallAllowed(name)
                    : nameAllowed(declaring) && (declaring.startsWith(ECARX_PREFIX) ? ecarxAllowed(name) : carAllowed(name));
            if (!ok) {
                throw new Refusal(refuse("to call " + declaring + "." + name));
            }
            if (name.equals("getCarManager")
                    && !(args != null && args.length == 1
                            && (signal ? SIGNAL_SERVICE.equals(args[0])
                                    : PROPERTY_SERVICE.equals(args[0]) || Listening.SETTING_ZEEKR_SERVICE.equals(args[0])))) {
                throw new Refusal("ReflectGate only asks for the " + (signal ? SIGNAL_SERVICE : PROPERTY_SERVICE) + " service");
            }
            try {
                return method.invoke(target, args);
            } catch (InvocationTargetException e) {
                Throwable cause = e.getCause();
                if (cause instanceof Exception) {
                    throw (Exception) cause;
                }
                throw e;
            }
        }
    }

    /** The public method by exact parameter types. Refused when it is not declared by an android.car or com.ecarx type. */
    static Call get(Class<?> type, String name, Class<?>... types) throws NoSuchMethodException {
        return new Call(declaredByAllowed(type, type.getMethod(name, types)));
    }

    /** The first public method with this name and parameter count, or null when there is none. */
    static Call find(Class<?> type, String name, int params) {
        for (Method m : type.getMethods()) {
            if (m.getName().equals(name) && m.getParameterTypes().length == params) {
                return new Call(declaredByAllowed(type, m));
            }
        }
        return null;
    }

    /**
     * The method itself when an allowed class declares it. Vendor implementation classes sit outside the allowed prefixes
     * (the 7X's are {@code com.zeekrlife.adaptapi.car.impl}), so otherwise the same method is looked up on the allowed
     * superclasses and interfaces. None found: refused.
     */
    private static Method declaredByAllowed(Class<?> type, Method m) {
        if (anyAllowed(m.getDeclaringClass().getName())) {
            return m;
        }
        List<Class<?>> todo = new ArrayList<>();
        Set<Class<?>> seen = new HashSet<>();
        todo.add(type);
        for (int i = 0; i < todo.size(); i++) {
            Class<?> t = todo.get(i);
            if (!seen.add(t)) {
                continue;
            }
            if (anyAllowed(t.getName())) {
                try {
                    Method up = t.getMethod(m.getName(), m.getParameterTypes());
                    if (anyAllowed(up.getDeclaringClass().getName())) {
                        return up;
                    }
                } catch (NoSuchMethodException ignored) {
                    // not declared on this one
                }
            }
            if (t.getSuperclass() != null) {
                todo.add(t.getSuperclass());
            }
            todo.addAll(Arrays.asList(t.getInterfaces()));
        }
        throw new Refusal(refuse(m.getDeclaringClass().getName() + "." + m.getName()));
    }


    /** "name(Type,Type)" of every public method except Object's, for the catalogue. Names only: nothing here can be invoked. */
    static List<String> signatures(Class<?> type) {
        List<String> out = new ArrayList<>();
        for (Method m : type.getMethods()) {
            if (m.getDeclaringClass() == Object.class) {
                continue;
            }
            StringBuilder sig = new StringBuilder(m.getName()).append('(');
            Class<?>[] p = m.getParameterTypes();
            for (int i = 0; i < p.length; i++) {
                sig.append(i == 0 ? "" : ",").append(p[i].getSimpleName());
            }
            out.add(sig.append(')').toString());
        }
        return out;
    }

    /** One static int constant of an interface. */
    static final class IntConstant {
        final String name;
        final int value;

        IntConstant(String name, int value) {
            this.name = name;
            this.value = value;
        }
    }

    /** The static int constants an android.car or com.ecarx type declares, in declaration order; unreadable ones are left out. */
    static List<IntConstant> intConstants(Class<?> type) {
        if (!anyAllowed(type.getName())) {
            throw new Refusal(refuse(type.getName()));
        }
        List<IntConstant> out = new ArrayList<>();
        for (Field f : type.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) || f.getType() != int.class) {
                continue;
            }
            try {
                out.add(new IntConstant(f.getName(), f.getInt(null)));
            } catch (Throwable ignored) {
                // inaccessible constant
            }
        }
        return out;
    }

    /** The static String field names an android.car or com.ecarx type declares (names only, no field read). */
    static List<String> stringFieldNames(Class<?> type) {
        if (!anyAllowed(type.getName())) {
            throw new Refusal(refuse(type.getName()));
        }
        List<String> out = new ArrayList<>();
        for (Field f : type.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) && f.getType() == String.class) {
                out.add(f.getName());
            }
        }
        return out;
    }

    /** Static int constants from {@code type} and its allowed superclasses/interfaces, deduped by name. */
    static List<IntConstant> allIntConstants(Class<?> type) {
        List<IntConstant> out = new ArrayList<>();
        Set<String> seenNames = new HashSet<>();
        List<Class<?>> todo = new ArrayList<>();
        Set<Class<?>> visited = new HashSet<>();
        todo.add(type);
        for (int i = 0; i < todo.size(); i++) {
            Class<?> c = todo.get(i);
            if (c == null || !visited.add(c)) {
                continue;
            }
            if (anyAllowed(c.getName())) {
                for (IntConstant ic : intConstants(c)) {
                    if (seenNames.add(ic.name)) {
                        out.add(ic);
                    }
                }
            }
            if (c.getSuperclass() != null) {
                todo.add(c.getSuperclass());
            }
            todo.addAll(Arrays.asList(c.getInterfaces()));
        }
        return out;
    }

    /* ------------------------------------------------------------------ listeners (raw capture, DECISIONS PA2, PA3 OP1) */

    /**
     * Everything that registers a listener lives in this one nested class, so the rules that keep the other gate entries free of
     * callbacks and proxies (ProbeTests carPropertiesGuards) can read the rest of the file without it.
     */
    static final class Listening {
        /** Zeekr's read-only settings property manager (blind-spot mirror lamp LCMA; facts credited to dts88/zeekr-shortcut-car PR #174). */
        static final String SETTING_ZEEKR_SERVICE = "setting_zeekr";

        private Listening() {
        }

        /**
         * The only listener methods ever invoked (raw capture, DECISIONS PA2/PA3): "Declaring.name(Param,Param)" by simple names, as
         * {@link #signatures} prints them with the declaring type in front. Reached only through {@link #listenMethod}.
         */
        static final Set<String> LISTEN_ALLOWED = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
                "ISensor.registerListener(ISensorListener,int)",
                "ISensor.unregisterListener(ISensorListener)",
                "ICarFunction.registerFunctionValueWatcher(IFunctionValueWatcher)",
                "ICarFunction.registerFunctionValueWatcher(int[],IFunctionValueWatcher)",
                "ICarFunction.unregisterFunctionValueWatcher(IFunctionValueWatcher)")));

        private static final Pattern LISTENER_NAME = Pattern.compile(".*(Listener|Watcher|Callback)$");

        /** One callback of the car, as the listener object saw it: no method was called on any argument. */
        static final class Push {
            final String method;
            /** Boxed numbers, String, Enum, {@link RawForm.ArrayHead} or {@link RawForm.Opaque}; never a car object. */
            final Object[] args;
            final long nanos;

            Push(String method, Object[] args, long nanos) {
                this.method = method;
                this.args = args;
                this.nanos = nanos;
            }
        }

        /** Where a listener's callbacks go. Must not block and must not throw. */
        interface Sink {
            void offer(Push push);
        }

        private static final Map<Object, Boolean> MADE = Collections.synchronizedMap(new IdentityHashMap<Object, Boolean>());

        /** Longest array copied out of a callback (bytes get more: they are hashed whole). */
        static final int ARG_ARRAY_MAX = 64;
        static final int ARG_BYTES_MAX = 65_536;

        /** A listener that is a stub for the car's own listener interface: it records and returns the default value. */
        static final class Listener {
            final Object proxy;
            private final Handler handler;

            private Listener(Object proxy, Handler handler) {
                this.proxy = proxy;
                this.handler = handler;
            }

            /** From now on the callbacks are only counted ({@link #afterClose}). */
            void close() {
                handler.closed = true;
            }

            long afterClose() {
                return handler.afterClose;
            }

            long threw() {
                return handler.threw;
            }
        }

        /** The one invocation handler. It reads the callback's arguments by type and calls nothing on them. */
        private static final class Handler implements InvocationHandler {
            private final Sink sink;
            volatile boolean closed;
            volatile long afterClose;
            volatile long threw;

            Handler(Sink sink) {
                this.sink = sink;
            }

            @Override
            public Object invoke(Object proxy, Method method, Object[] args) {
                try {
                    String name = method.getName();
                    Class<?>[] p = method.getParameterTypes();
                    if (p.length == 0 && name.equals("hashCode")) {
                        return System.identityHashCode(proxy);
                    }
                    if (p.length == 1 && name.equals("equals") && p[0] == Object.class) {
                        return proxy == args[0];
                    }
                    if (p.length == 0 && name.equals("toString")) {
                        return "probe-listener";
                    }
                    if (closed) {
                        afterClose++;
                    } else {
                        Object[] copy = new Object[args == null ? 0 : args.length];
                        for (int i = 0; i < copy.length; i++) {
                            copy[i] = snapshot(args[i]);
                        }
                        sink.offer(new Push(name, copy, System.nanoTime()));
                    }
                    return zero(method.getReturnType());
                } catch (Throwable t) {
                    threw++;
                    try {
                        return zero(method.getReturnType());
                    } catch (Throwable ignored) {
                        return null;
                    }
                }
            }
        }

        /** A boxed zero of the exact primitive return type (a null for a primitive would throw in the car's thread). */
        private static Object zero(Class<?> t) {
            if (!t.isPrimitive() || t == void.class) {
                return null;
            }
            if (t == boolean.class) {
                return Boolean.FALSE;
            }
            if (t == int.class) {
                return 0;
            }
            if (t == long.class) {
                return 0L;
            }
            if (t == float.class) {
                return 0f;
            }
            if (t == double.class) {
                return 0d;
            }
            if (t == short.class) {
                return (short) 0;
            }
            if (t == byte.class) {
                return (byte) 0;
            }
            return (char) 0;
        }

        /** Exact classes only (never instanceof Number or CharSequence). Nothing is called on a car object but getClass and, for an enum, name. */
        private static Object snapshot(Object a) {
            if (a == null) {
                return null;
            }
            Class<?> c = a.getClass();
            if (c == Integer.class || c == Long.class || c == Float.class || c == Double.class || c == Short.class || c == Byte.class
                    || c == Boolean.class || c == Character.class || c == String.class) {
                return a;
            }
            if (c.isArray()) {
                Class<?> e = c.getComponentType();
                if (e == byte.class) {
                    byte[] b = (byte[]) a;
                    return new RawForm.ArrayHead(Arrays.copyOf(b, Math.min(b.length, ARG_BYTES_MAX)), b.length);
                }
                if (e == int.class) {
                    int[] x = (int[]) a;
                    return new RawForm.ArrayHead(Arrays.copyOf(x, Math.min(x.length, ARG_ARRAY_MAX)), x.length);
                }
                if (e == float.class) {
                    float[] x = (float[]) a;
                    return new RawForm.ArrayHead(Arrays.copyOf(x, Math.min(x.length, ARG_ARRAY_MAX)), x.length);
                }
                if (e == long.class) {
                    long[] x = (long[]) a;
                    return new RawForm.ArrayHead(Arrays.copyOf(x, Math.min(x.length, ARG_ARRAY_MAX)), x.length);
                }
                if (e == short.class) {
                    short[] x = (short[]) a;
                    return new RawForm.ArrayHead(Arrays.copyOf(x, Math.min(x.length, ARG_ARRAY_MAX)), x.length);
                }
                if (c == Object[].class || !e.isPrimitive()) {
                    return new RawForm.Opaque(c.getSimpleName(), ((Object[]) a).length);
                }
                return new RawForm.Opaque(c.getSimpleName(), -1);
            }
            if (a instanceof Enum) {
                return a;
            }
            return new RawForm.Opaque(c.getSimpleName(), -1);
        }

        /**
         * A listener object for one of the car's own listener interfaces: an interface under android.car. or com.ecarx. whose simple name
         * ends in Listener, Watcher or Callback. It is a java.lang.reflect.Proxy built here and nowhere else in the probe.
         */
        static Listener listener(Class<?> iface, Sink sink) {
            if (iface == null || !iface.isInterface() || !nameAllowed(iface.getName()) || !LISTENER_NAME.matcher(iface.getSimpleName()).matches()) {
                throw new Refusal(refuse(iface == null ? "a null listener type" : "a listener of " + iface.getName()));
            }
            Handler h = new Handler(sink);
            Object proxy = java.lang.reflect.Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[] {iface}, h);
            MADE.put(proxy, Boolean.TRUE);
            return new Listener(proxy, h);
        }

        /** The listener interface a registering method takes first (null when the object has no such method): a type only, nothing is invoked. */
        static Class<?> listenerType(Class<?> type, String name, int params) {
            for (Method m : type.getMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (m.getName().equals(name) && p.length == params) {
                    for (Class<?> c : p) {
                        if (c.isInterface() && nameAllowed(c.getName()) && LISTENER_NAME.matcher(c.getSimpleName()).matches()) {
                            return c;
                        }
                    }
                }
            }
            return null;
        }

        /** "Declaring.name(Type,Type)" by simple names. */
        private static String listenSignature(Method m) {
            StringBuilder sig = new StringBuilder(m.getDeclaringClass().getSimpleName()).append('.').append(m.getName()).append('(');
            Class<?>[] p = m.getParameterTypes();
            for (int i = 0; i < p.length; i++) {
                sig.append(i == 0 ? "" : ",").append(p[i].getSimpleName());
            }
            return sig.append(')').toString();
        }

        private static boolean listenAllowed(Method m) {
            return nameAllowed(m.getDeclaringClass().getName()) && m.getDeclaringClass().getName().startsWith(ECARX_PREFIX)
                    && LISTEN_ALLOWED.contains(listenSignature(m));
        }

        /** A listener method that passed {@link #LISTEN_ALLOWED}; checked again on every invoke. */
        static final class Listen {
            private final Method method;

            private Listen(Method method) {
                this.method = method;
            }

            /** Arguments: an int, an int[], or a listener made by {@link #listener} (the Proxy itself). Nothing from the car goes back to it. */
            Object run(Object target, Object... args) throws Exception {
                if (!listenAllowed(method)) {
                    throw new Refusal(refuse("to listen with " + method.getDeclaringClass().getName() + "." + method.getName()));
                }
                for (Object a : args == null ? new Object[0] : args) {
                    boolean ok = a != null && (a.getClass() == Integer.class || a.getClass() == int[].class || MADE.containsKey(a));
                    if (!ok) {
                        throw new Refusal("ReflectGate lets a listener call pass only an int, an int[] or its own listener");
                    }
                }
                try {
                    return method.invoke(target, args);
                } catch (InvocationTargetException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof Exception) {
                        throw (Exception) cause;
                    }
                    throw e;
                }
            }
        }

        /**
         * Connects {@code android.car.Car} with {@code CarServiceLifecycleListener} when available (so a car-service restart does not kill
         * the process), falling back to {@code createCar(Context)}. Read-only: only invokes {@code createCar} through {@link ReflectGate}.
         */
        static Object connectCar(Class<?> carClass, Object appContext, final Runnable onReady, final Runnable onLost) throws Exception {
            Call create4 = find(carClass, "createCar", 4);
            if (create4 != null) {
                try {
                    Class<?> iface = forName("android.car.Car$CarServiceLifecycleListener");
                    Listener l = listener(iface, new Sink() {
                        @Override
                        public void offer(Push push) {
                            if ("onLifecycleChanged".equals(push.method) && push.args.length > 1) {
                                boolean ready = Boolean.TRUE.equals(push.args[1]);
                                if (ready && onReady != null) {
                                    onReady.run();
                                } else if (!ready && onLost != null) {
                                    onLost.run();
                                }
                            }
                        }
                    });
                    Object car = create4.run(null, appContext, null, Long.valueOf(0L), l.proxy);
                    if (car != null) {
                        return car;
                    }
                } catch (ClassNotFoundException ignored) {
                    // fall back to 1-arg createCar
                } catch (NoSuchMethodException ignored) {
                    // fall back to 1-arg createCar
                }
            }
            Call create1 = find(carClass, "createCar", 1);
            if (create1 == null) {
                return null;
            }
            Object car = create1.run(null, appContext);
            if (car != null && onReady != null) {
                onReady.run();
            }
            return car;
        }

        /** Read-only DimInteraction / NaviInteraction callback hooks (strictly com.ecarx.xui.adaptapi.diminteraction.*). */
        private static final String DIM_PREFIX = "com.ecarx.xui.adaptapi.diminteraction.";
        private static final Pattern DIM_OBSERVER_NAME = Pattern.compile(".*(Listener|Watcher|Callback|Observer)$");
        private static final String[][] DIM_CALLBACK_PAIRS = {
            {"registerProjectionScreenEventCallback", "unregisterProjectionScreenEventCallback"},
            {"registerDimDisplayEventCallback", "unRegisterDimDisplayEventCallback"},
            {"registerDimDisplaySwitchEventCallback", "unregisterDimDisplaySwitchEventCallback"},
            {"registerDim3DCarModeCallback", "unRegisterDim3DCarModeCallback"},
            {"registerInteractionCallback", "unregisterInteractionCallback"},
            {"registerProjectionScreenCallback", "unregisterProjectionScreenCallback"},
            {"registerNavigationInteractionCallback", "unregisterNavigationInteractionCallback"}
        };

        /** Active read-only DimInteraction callback registrations; {@link #unregister()} detaches all of them once. */
        static final class DimHooks {
            private final List<Object[]> active;
            final Json.Obj status;

            DimHooks(List<Object[]> active, Json.Obj status) {
                this.active = active;
                this.status = status;
            }

            void unregister() {
                for (Object[] item : active) {
                    Listener l = (Listener) item[0];
                    l.close();
                    Object target = item[1];
                    Method unreg = (Method) item[2];
                    if (unreg != null) {
                        try {
                            unreg.invoke(target, l.proxy);
                        } catch (Throwable ignored) {
                            // already disconnected
                        }
                    }
                }
                active.clear();
            }
        }

        /** Registers read-only Proxy observers on DimInteraction and NaviInteraction; every callback pushes to {@code sink}. */
        static DimHooks attachDim(Object dim, Object navi, final Sink sink) {
            List<Object[]> active = new ArrayList<>();
            Json.Obj status = Json.obj();
            if (sink == null) {
                return new DimHooks(active, status.put("_status", "no-sink"));
            }
            Sink prefixed = new Sink() {
                @Override
                public void offer(Push push) {
                    sink.offer(new Push("dim:" + push.method, push.args, push.nanos));
                }
            };
            Object[][] targets = {{"dim", dim}, {"navi", navi}};
            for (Object[] pair : targets) {
                String tag = (String) pair[0];
                Object target = pair[1];
                if (target == null) {
                    continue;
                }
                for (String[] names : DIM_CALLBACK_PAIRS) {
                    Method reg = findDimCallbackMethod(target.getClass(), names[0]);
                    if (reg == null) {
                        continue;
                    }
                    Class<?> iface = reg.getParameterTypes()[0];
                    Method unreg = findDimCallbackMethod(target.getClass(), names[1]);
                    try {
                        Handler h = new Handler(prefixed);
                        Object proxy = java.lang.reflect.Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[] {iface}, h);
                        MADE.put(proxy, Boolean.TRUE);
                        Listener l = new Listener(proxy, h);
                        Object res = reg.invoke(target, proxy);
                        active.add(new Object[] {l, target, unreg});
                        status.put(tag + "." + names[0], "ok:" + res + "(" + iface.getSimpleName() + ")");
                    } catch (Throwable t) {
                        status.put(tag + "." + names[0], "!" + EcarxReader.describe(t));
                    }
                }
            }
            return new DimHooks(active, status);
        }

        private static Method findDimCallbackMethod(Class<?> type, String methodName) {
            for (Method m : type.getMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (m.getName().equals(methodName) && p.length == 1 && p[0].isInterface()
                        && p[0].getName().startsWith(DIM_PREFIX)
                        && DIM_OBSERVER_NAME.matcher(p[0].getSimpleName()).matches()) {
                    try {
                        return declaredByAllowed(type, m);
                    } catch (Refusal ignored) {
                        // not declared by an allowed com.ecarx type
                    }
                }
            }
            return null;
        }

        /** The public listener method by exact parameter types; refused unless it is one of the five in {@link #LISTEN_ALLOWED}. */
        static Listen listenMethod(Class<?> type, String name, Class<?>... types) throws NoSuchMethodException {
            Method m = declaredByAllowed(type, type.getMethod(name, types));
            if (!listenAllowed(m)) {
                throw new Refusal(refuse(m.getDeclaringClass().getName() + "." + m.getName()));
            }
            return new Listen(m);
        }

        /* ------------------------------------------------------------------ extra read-only android.car managers & setting_zeekr push */

        private static final String[] EXTRA_CAR_SERVICES = {
            "vehicle_map_service", "vms_subscriber", "sensor", "vendor_extension",
            "car_navigation_service", "cluster_service", "cluster_home_service",
            "drivingstate", "uxrestriction", "projection",
            "car_zeekrdiag", "zeekrdiag", "car_rsem_service", "light_zeekr"
        };

        private static final String[] LIVE_EXTRA_CAR_SERVICES = {
            "sensor", "cluster_home_service", "drivingstate", "uxrestriction",
            "projection", "vms_subscriber", "car_navigation_service", "cluster_service"
        };

        private static final String[] EXTRA_CAR_GETTERS = {
            "getSupportedSensors", "getAvailableLayers", "getProperties", "getInstrumentClusterInfo",
            "getClusterState", "getCurrentCarDrivingState", "getCurrentCarUxRestrictions",
            "getProjectionOptions", "getCarNavigationStatus"
        };

        private static final int MAX_CAR_SENSORS = 32;

        private static Method findAllowedCarMethod(Class<?> type, String name, Class<?>... params) {
            try {
                Method m = declaredByAllowed(type, type.getMethod(name, params));
                if (m.getDeclaringClass().getName().startsWith(CAR_PREFIX)) {
                    return m;
                }
            } catch (NoSuchMethodException | Refusal ignored) {
                // absent or not declared on an android.car type
            }
            return null;
        }

        private static Method findCarCallbackMethod(Class<?> type, String methodName) {
            for (Method m : type.getMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (m.getName().equals(methodName) && p.length == 1 && p[0].isInterface()
                        && p[0].getName().startsWith(CAR_PREFIX)
                        && LISTENER_NAME.matcher(p[0].getSimpleName()).matches()) {
                    try {
                        Method up = declaredByAllowed(type, m);
                        if (up.getDeclaringClass().getName().startsWith(CAR_PREFIX)) {
                            return up;
                        }
                    } catch (Refusal ignored) {
                        // not declared on android.car
                    }
                }
            }
            return null;
        }

        private static String describeInvoke(Throwable t) {
            if (t instanceof InvocationTargetException) {
                Throwable c = ((InvocationTargetException) t).getCause();
                if (c != null) {
                    return EcarxReader.describe(c);
                }
            }
            return EcarxReader.describe(t);
        }

        private static String safeCarText(Object v) {
            if (v == null) {
                return "null";
            }
            if (v instanceof int[]) {
                int[] a = (int[]) v;
                StringBuilder sb = new StringBuilder("[");
                for (int i = 0; i < a.length && i < MAX_CAR_SENSORS; i++) {
                    sb.append(i == 0 ? "" : ",").append(a[i]);
                }
                if (a.length > MAX_CAR_SENSORS) {
                    sb.append(",...").append(a.length);
                }
                return sb.append(']').toString();
            }
            String s = String.valueOf(v);
            if (s.length() > NavSweep.MAX_SETTING_CHARS || s.indexOf('@') >= 0) {
                return "<" + s.length() + " chars>";
            }
            return s;
        }

        private static Json.Arr sortedSigs(Class<?> c) {
            Set<String> sorted = new java.util.TreeSet<>(signatures(c));
            Json.Arr arr = Json.arr();
            for (String s : sorted) {
                arr.add(s);
            }
            return arr;
        }

        /** One-shot read-only inspection of extra android.car.Car managers for Run all checks; always disconnects in finally. */
        static Json.Obj probeExtraCarManagers(String carClassName, Object appContext) {
            Json.Obj out = Json.obj();
            Object car = null;
            try {
                Class<?> carClass = forName(carClassName);
                car = connectCar(carClass, appContext, null, null);
                if (car == null) {
                    return out.put("status", "null");
                }
                Method getMgr = findAllowedCarMethod(car.getClass(), "getCarManager", String.class);
                if (getMgr == null) {
                    return out.put("status", "no-getCarManager");
                }
                out.put("status", "ok");
                Json.Obj svcs = Json.obj();
                for (String svc : EXTRA_CAR_SERVICES) {
                    try {
                        Object mgr = getMgr.invoke(car, svc);
                        if (mgr == null) {
                            svcs.put(svc, "null");
                            continue;
                        }
                        Json.Obj info = Json.obj().put("class", mgr.getClass().getName()).put("methods", sortedSigs(mgr.getClass()));
                        Json.Obj reads = Json.obj();
                        int[] sensorIds = null;
                        for (String getter : EXTRA_CAR_GETTERS) {
                            if (CAR_FORBIDDEN.matcher(getter).find()) {
                                continue;
                            }
                            Method gm = findAllowedCarMethod(mgr.getClass(), getter);
                            if (gm == null) {
                                continue;
                            }
                            try {
                                Object v = gm.invoke(mgr);
                                if ("getSupportedSensors".equals(getter) && v instanceof int[]) {
                                    sensorIds = (int[]) v;
                                }
                                reads.put(getter, safeCarText(v));
                            } catch (Throwable t) {
                                reads.put(getter, "!" + describeInvoke(t));
                            }
                        }
                        if (sensorIds != null) {
                            Method latest = findAllowedCarMethod(mgr.getClass(), "getLatestSensorEvent", int.class);
                            if (latest != null) {
                                Json.Obj events = Json.obj();
                                for (int i = 0; i < sensorIds.length && i < MAX_CAR_SENSORS; i++) {
                                    int sid = sensorIds[i];
                                    try {
                                        events.put(String.valueOf(sid), safeCarText(latest.invoke(mgr, Integer.valueOf(sid))));
                                    } catch (Throwable t) {
                                        events.put(String.valueOf(sid), "!" + describeInvoke(t));
                                    }
                                }
                                reads.put("latestSensorEvents", events);
                            }
                        }
                        info.put("reads", reads);
                        svcs.put(svc, info);
                    } catch (Throwable t) {
                        svcs.put(svc, "!" + describeInvoke(t));
                    }
                }
                out.put("services", svcs);
                // Inspect setting_zeekr state-change callback signature without registering
                try {
                    Object sz = getMgr.invoke(car, SETTING_ZEEKR_SERVICE);
                    if (sz != null) {
                        Method reg = findCarCallbackMethod(sz.getClass(), "registerSettingCallback");
                        if (reg != null) {
                            Class<?> iface = reg.getParameterTypes()[0];
                            out.put("settingZeekrCallback", Json.obj().put("iface", iface.getName())
                                    .put("methods", sortedSigs(iface)));
                        }
                    }
                } catch (Throwable t) {
                    out.put("settingZeekrCallback", "!" + describeInvoke(t));
                }
            } catch (Refusal e) {
                throw e;
            } catch (Throwable t) {
                out.put("status", "error: " + describeInvoke(t));
            } finally {
                if (car != null) {
                    try {
                        Call disc = find(car.getClass(), "disconnect", 0);
                        if (disc != null) {
                            disc.run(car);
                        }
                    } catch (Throwable ignored) {
                        // best-effort disconnect
                    }
                }
            }
            return out;
        }

        private static final class BoundCarGetter {
            final String key;
            final Object target;
            final Method method;
            final boolean hasIntArg;
            final int intArg;

            BoundCarGetter(String key, Object target, Method method, boolean hasIntArg, int intArg) {
                this.key = key;
                this.target = target;
                this.method = method;
                this.hasIntArg = hasIntArg;
                this.intArg = intArg;
            }
        }

        /** Live read-only session for extra android.car managers + setting_zeekr state-change push during Raw capture. */
        static final class ExtraCarSession {
            final Json.Obj status;
            private Object car;
            private Listener settingListener;
            private Object settingTarget;
            private Method settingUnreg;
            private final List<BoundCarGetter> getters;

            ExtraCarSession(Json.Obj status, Object car, Listener settingListener, Object settingTarget,
                    Method settingUnreg, List<BoundCarGetter> getters) {
                this.status = status;
                this.car = car;
                this.settingListener = settingListener;
                this.settingTarget = settingTarget;
                this.settingUnreg = settingUnreg;
                this.getters = getters;
            }

            void pollFast(RawForm form, RawCapture.ExtraObserver out) {
                for (BoundCarGetter g : getters) {
                    try {
                        Object v = g.hasIntArg ? g.method.invoke(g.target, Integer.valueOf(g.intArg)) : g.method.invoke(g.target);
                        if (v != null && !(v instanceof Number) && !(v instanceof Boolean) && !(v instanceof Enum)) {
                            v = safeCarText(v);
                        }
                        out.onRead(g.key, form.of(v, false, 0), true, true);
                    } catch (Throwable t) {
                        out.onRead(g.key, "!" + describeInvoke(t), true, false);
                    }
                }
            }

            void stop() {
                if (settingListener != null) {
                    settingListener.close();
                    if (settingTarget != null && settingUnreg != null) {
                        try {
                            settingUnreg.invoke(settingTarget, settingListener.proxy);
                        } catch (Throwable ignored) {
                            // already disconnected
                        }
                    }
                    settingListener = null;
                    settingTarget = null;
                    settingUnreg = null;
                }
                getters.clear();
                if (car != null) {
                    try {
                        Call disc = find(car.getClass(), "disconnect", 0);
                        if (disc != null) {
                            disc.run(car);
                        }
                    } catch (Throwable ignored) {
                        // already disconnected
                    }
                    car = null;
                }
            }
        }

        /** Opens a live read-only ExtraCarSession: setting_zeekr push callback + extra android.car manager getters. */
        static ExtraCarSession openExtraCar(String carClassName, Object appContext, final Sink pushSink) {
            Json.Obj status = Json.obj();
            List<BoundCarGetter> getters = new ArrayList<>();
            Object car = null;
            Listener settingListener = null;
            Object settingTarget = null;
            Method settingUnreg = null;
            try {
                Class<?> carClass = forName(carClassName);
                car = connectCar(carClass, appContext, null, null);
                if (car == null) {
                    return new ExtraCarSession(status.put("status", "null"), null, null, null, null, getters);
                }
                Method getMgr = findAllowedCarMethod(car.getClass(), "getCarManager", String.class);
                if (getMgr == null) {
                    return new ExtraCarSession(status.put("status", "no-getCarManager"), car, null, null, null, getters);
                }
                status.put("status", "ok");
                // 1. Attach read-only setting_zeekr state-change push callback
                if (pushSink != null) {
                    try {
                        Object sz = getMgr.invoke(car, SETTING_ZEEKR_SERVICE);
                        if (sz == null) {
                            status.put("settingCallback", "null-manager");
                        } else {
                            Method reg = findCarCallbackMethod(sz.getClass(), "registerSettingCallback");
                            Method unreg = findCarCallbackMethod(sz.getClass(), "unregisterSettingCallback");
                            if (reg == null) {
                                status.put("settingCallback", "no-method");
                            } else {
                                Class<?> iface = reg.getParameterTypes()[0];
                                Sink prefixed = new Sink() {
                                    @Override
                                    public void offer(Push push) {
                                        pushSink.offer(new Push("zeekr:" + push.method, push.args, push.nanos));
                                    }
                                };
                                Handler h = new Handler(prefixed);
                                Object proxy = java.lang.reflect.Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[] {iface}, h);
                                MADE.put(proxy, Boolean.TRUE);
                                settingListener = new Listener(proxy, h);
                                settingTarget = sz;
                                settingUnreg = unreg;
                                Object res = reg.invoke(sz, proxy);
                                status.put("settingCallback", Json.obj().put("status", "ok:" + res)
                                        .put("iface", iface.getName()).put("methods", sortedSigs(iface)));
                            }
                        }
                    } catch (Throwable t) {
                        status.put("settingCallback", "!" + describeInvoke(t));
                    }
                }
                // 2. Bind read-only getters on live extra android.car managers
                Json.Obj svcs = Json.obj();
                for (String svc : LIVE_EXTRA_CAR_SERVICES) {
                    try {
                        Object mgr = getMgr.invoke(car, svc);
                        if (mgr == null) {
                            svcs.put(svc, "null");
                            continue;
                        }
                        int boundHere = 0;
                        int[] sensorIds = null;
                        for (String getter : EXTRA_CAR_GETTERS) {
                            if (CAR_FORBIDDEN.matcher(getter).find()) {
                                continue;
                            }
                            Method gm = findAllowedCarMethod(mgr.getClass(), getter);
                            if (gm == null) {
                                continue;
                            }
                            if ("getSupportedSensors".equals(getter)) {
                                try {
                                    Object v = gm.invoke(mgr);
                                    if (v instanceof int[]) {
                                        sensorIds = (int[]) v;
                                    }
                                } catch (Throwable ignored) {
                                    // sensor list unavailable
                                }
                                continue;
                            }
                            getters.add(new BoundCarGetter("car:" + svc + "." + getter, mgr, gm, false, 0));
                            boundHere++;
                        }
                        if (sensorIds != null) {
                            Method latest = findAllowedCarMethod(mgr.getClass(), "getLatestSensorEvent", int.class);
                            if (latest != null) {
                                for (int i = 0; i < sensorIds.length && i < MAX_CAR_SENSORS; i++) {
                                    getters.add(new BoundCarGetter("car:sensor:" + sensorIds[i], mgr, latest, true, sensorIds[i]));
                                    boundHere++;
                                }
                            }
                        }
                        svcs.put(svc, Json.obj().put("class", mgr.getClass().getName()).put("bound", boundHere));
                    } catch (Throwable t) {
                        svcs.put(svc, "!" + describeInvoke(t));
                    }
                }
                status.put("services", svcs).put("getterCount", getters.size());
            } catch (Refusal e) {
                throw e;
            } catch (Throwable t) {
                status.put("status", "error: " + describeInvoke(t));
            }
            return new ExtraCarSession(status, car, settingListener, settingTarget, settingUnreg, getters);
        }
    }
}
