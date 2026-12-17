package com.zkerhub.link.readings;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.util.DisplayMetrics;
import android.view.Display;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Read-only HUD / DIM navigation & environment discovery probe.
 *
 * <p>Inspects ECARX DimInteraction (IDimMenuInteraction, INaviInteraction, IVendorInteraction, IMediaInteraction),
 * android.car.Car service constants, public non-private system tables (via {@link NavSettings}) and Android displays
 * ({@link DisplayManager}). Strictly read-only: every car/ECARX call goes through {@link ReflectGate} getters only.</p>
 */
final class DimProbe {
    static final String DIM_CLASS = "com.ecarx.xui.adaptapi.diminteraction.DimInteraction";

    private static final String[] INSPECT_CLASSES = {
        DIM_CLASS,
        "com.ecarx.xui.adaptapi.diminteraction.IDimMenuInteraction",
        "com.ecarx.xui.adaptapi.diminteraction.INaviInteraction",
        "com.ecarx.xui.adaptapi.diminteraction.IVendorInteraction",
        "com.ecarx.xui.adaptapi.diminteraction.IMediaInteraction",
        "com.ecarx.xui.adaptapi.device.Device",
        "com.ecarx.xui.adaptapi.device.ext.ISystemMode",
        "com.ecarx.xui.adaptapi.uiinteraction.UiInteraction",
        "com.ecarx.xui.adaptapi.uiinteraction.IMultiWindow",
        "android.car.Car",
        "android.car.navigation.CarNavigationStatusManager",
        "android.car.cluster.CarInstrumentClusterManager",
        "android.car.CarProjectionManager"
    };

    private static final String[] DIM_SUBS = {
        "getDimMenuInteraction", "getNaviInteraction", "getVendorInteraction", "getMediaInteraction"
    };

    private static final String[] DIM_GETTERS = {
        "getNaviMode", "getMenuTab", "getCurrentTab", "getDimDisplayMode", "getDisplayMode", "getCurrentMode",
        "getNaviStatus", "getNavigationStatus", "isNavigating", "getSupportedMenuTab",
        "getProjectionScreenInfo", "getExtensionInfo", "getTheme", "getSwitchMode", "getClusterDisplayState",
        "getDimDisplayCardItem", "getShowPresentationOption"
    };

    private DimProbe() {
    }

    /** Static API & Car service discovery + one-shot read-only DimInteraction snapshot for Run all checks. */
    static Json.Obj probeDim(Context context) {
        return probeDim(DIM_CLASS, context);
    }

    static Json.Obj probeDim(String dimClassName, Context context) {
        Json.Obj out = Json.obj();
        out.put("carServices", carServices());
        out.put("apiSignatures", apiSignatures());
        out.put("dimLive", dimSnapshot(dimClassName, context));
        if (context != null) {
            out.put("extraCarManagers", ReflectGate.Listening.probeExtraCarManagers("android.car.Car", context));
        }
        return out;
    }

    /** Every public static String *_SERVICE constant name on android.car.Car (names only, read-only). */
    static Json.Arr carServices() {
        Json.Arr services = Json.arr();
        try {
            Class<?> car = ReflectGate.load("android.car.Car");
            Set<String> sorted = new TreeSet<>();
            for (String name : ReflectGate.stringFieldNames(car)) {
                if (name.endsWith("_SERVICE") && !Probes.isPrivateConstant(name)) {
                    sorted.add(name);
                }
            }
            for (String name : sorted) {
                services.add(name);
            }
        } catch (Throwable t) {
            services.add("!" + EcarxReader.describe(t));
        }
        return services;
    }

    /** Method signatures of key DIM/HUD/Navi/Car classes (names only, no static initialisers run). */
    static Json.Obj apiSignatures() {
        Json.Obj sigs = Json.obj();
        for (String name : INSPECT_CLASSES) {
            try {
                Class<?> c = ReflectGate.load(name);
                sigs.put(name, sortedSignatures(c));
            } catch (Throwable ignored) {
                // class absent on this car
            }
        }
        return sigs;
    }

    private static Json.Arr sortedSignatures(Class<?> c) {
        Set<String> sorted = new TreeSet<>(ReflectGate.signatures(c));
        Json.Arr arr = Json.arr();
        for (String s : sorted) {
            arr.add(s);
        }
        return arr;
    }

    private static Object createDim(String dimClassName, Context context) throws Exception {
        Class<?> cls = ReflectGate.forName(dimClassName);
        ReflectGate.Call create = ReflectGate.find(cls, "create", 1);
        if (create == null) {
            return null;
        }
        return create.run(null, context);
    }

    /** Connects DimInteraction read-only, lists runtime impl methods, and reads allowed zero-arg getters once. */
    static Json.Obj dimSnapshot(String dimClassName, Context context) {
        Json.Obj out = Json.obj();
        try {
            Object dim = createDim(dimClassName, context);
            if (dim == null) {
                return out.put("status", "null");
            }
            out.put("status", "ok").put("class", dim.getClass().getName()).put("methods", sortedSignatures(dim.getClass()));
            Json.Obj subs = Json.obj();
            Json.Obj reads = Json.obj();
            readGetters("dim", dim, reads);
            for (String subName : DIM_SUBS) {
                ReflectGate.Call call = ReflectGate.find(dim.getClass(), subName, 0);
                if (call == null) {
                    continue;
                }
                try {
                    Object sub = call.run(dim);
                    if (sub == null) {
                        subs.put(subName, "null");
                        continue;
                    }
                    subs.put(subName, Json.obj().put("class", sub.getClass().getName()).put("methods", sortedSignatures(sub.getClass())));
                    readGetters(subName, sub, reads);
                } catch (ReflectGate.Refusal e) {
                    throw e;
                } catch (Throwable t) {
                    subs.put(subName, "!" + EcarxReader.describe(t));
                }
            }
            out.put("subs", subs).put("reads", reads);
        } catch (ReflectGate.Refusal e) {
            throw e;
        } catch (Throwable t) {
            out.put("status", "error: " + EcarxReader.describe(t));
        }
        return out;
    }

    private static void readGetters(String prefix, Object target, Json.Obj into) {
        for (String getter : DIM_GETTERS) {
            ReflectGate.Call call = ReflectGate.find(target.getClass(), getter, 0);
            if (call == null) {
                continue;
            }
            try {
                Object v = call.run(target);
                into.put(prefix + "." + getter, sanitize(v == null ? "null" : String.valueOf(v)));
            } catch (ReflectGate.Refusal e) {
                throw e;
            } catch (Throwable t) {
                into.put(prefix + "." + getter, "!" + EcarxReader.describe(t));
            }
        }
    }

    private static String sanitize(String text) {
        if (text == null) {
            return "null";
        }
        if (text.length() > NavSweep.MAX_SETTING_CHARS || text.indexOf('@') >= 0) {
            return "<" + text.length() + " chars>";
        }
        return text;
    }

    /** A bound zero-arg read-only getter on a DimInteraction object. */
    private static final class BoundGetter {
        final String key;
        final Object target;
        final ReflectGate.Call call;

        BoundGetter(String key, Object target, ReflectGate.Call call) {
            this.key = key;
            this.target = target;
            this.call = call;
        }
    }

    /**
     * Read-only ExtraPoller for Raw capture (driving):
     * <ul>
     *   <li>1 Hz: all allowed zero-arg getters on DimInteraction and its sub-interactions.</li>
     *   <li>0.5 Hz (every 2 s): privacy-filtered {@link NavSettings} diff + {@link DisplayManager} display list.</li>
     * </ul>
     */
    static RawCapture.ExtraPoller dimAndEnvPoller(final Context context, final RawForm form) {
        return dimAndEnvPoller(DIM_CLASS, "android.car.Car", context, form);
    }

    static RawCapture.ExtraPoller dimAndEnvPoller(final String dimClassName, final Context context, final RawForm form) {
        return dimAndEnvPoller(dimClassName, "android.car.Car", context, form);
    }

    static RawCapture.ExtraPoller dimAndEnvPoller(final String dimClassName, final String carClassName, final Context context, final RawForm form) {
        return new RawCapture.ExtraPoller() {
            private final List<BoundGetter> getters = new ArrayList<>();
            private ReflectGate.Listening.DimHooks dimHooks;
            private ReflectGate.Listening.ExtraCarSession extraCar;
            private int fastTick;

            @Override
            public String start(ReflectGate.Listening.Sink pushSink) {
                getters.clear();
                fastTick = 0;
                Json.Obj out = Json.obj();
                out.put("carServices", carServices());
                Json.Obj dimInfo = Json.obj();
                Object dim = null;
                Object navi = null;
                try {
                    dim = createDim(dimClassName, context);
                    if (dim == null) {
                        dimInfo.put("status", "null");
                    } else {
                        dimInfo.put("status", "ok").put("class", dim.getClass().getName())
                                .put("methods", sortedSignatures(dim.getClass()));
                        bindGetters("dim:root", dim);
                        Json.Obj subs = Json.obj();
                        for (String subName : DIM_SUBS) {
                            ReflectGate.Call call = ReflectGate.find(dim.getClass(), subName, 0);
                            if (call == null) {
                                continue;
                            }
                            try {
                                Object sub = call.run(dim);
                                if (sub == null) {
                                    subs.put(subName, "null");
                                } else {
                                    if ("getNaviInteraction".equals(subName)) {
                                        navi = sub;
                                    }
                                    subs.put(subName, Json.obj().put("class", sub.getClass().getName())
                                            .put("methods", sortedSignatures(sub.getClass())));
                                    bindGetters("dim:" + subName, sub);
                                }
                            } catch (ReflectGate.Refusal e) {
                                throw e;
                            } catch (Throwable t) {
                                subs.put(subName, "!" + EcarxReader.describe(t));
                            }
                        }
                        dimInfo.put("subs", subs).put("getterCount", getters.size());
                        if (pushSink != null) {
                            dimHooks = ReflectGate.Listening.attachDim(dim, navi, pushSink);
                            dimInfo.put("callbacks", dimHooks.status);
                        }
                    }
                } catch (ReflectGate.Refusal e) {
                    throw e;
                } catch (Throwable t) {
                    dimInfo.put("status", "error: " + EcarxReader.describe(t));
                }
                out.put("dim", dimInfo);
                if (context != null || (carClassName != null && !"android.car.Car".equals(carClassName))) {
                    extraCar = ReflectGate.Listening.openExtraCar(carClassName, context, pushSink);
                    out.put("extraCar", extraCar.status);
                }
                return out.toString();
            }

            private void bindGetters(String prefix, Object target) {
                for (String getter : DIM_GETTERS) {
                    ReflectGate.Call call = ReflectGate.find(target.getClass(), getter, 0);
                    if (call != null) {
                        getters.add(new BoundGetter(prefix + "." + getter, target, call));
                    }
                }
            }

            @Override
            public void pollFast(RawCapture.ExtraObserver out) {
                for (BoundGetter g : getters) {
                    try {
                        Object v = g.call.run(g.target);
                        if (v instanceof String) {
                            v = sanitize((String) v);
                        }
                        out.onRead(g.key, form.of(v, false, 0), true, true);
                    } catch (ReflectGate.Refusal e) {
                        throw e;
                    } catch (Throwable t) {
                        out.onRead(g.key, "!" + EcarxReader.describe(t), true, false);
                    }
                }
                if (extraCar != null) {
                    extraCar.pollFast(form, out);
                }
                // Poll NavSettings and DisplayManager on the very first slot and every 2nd slot (~0.5 Hz)
                if ((fastTick++ & 1) == 0 && context != null) {
                    pollSettings(out);
                    pollDisplays(out);
                }
            }

            private void pollSettings(RawCapture.ExtraObserver out) {
                List<String> notes = new ArrayList<>();
                Map<String, String> all = NavSettings.read(context, notes);
                for (Map.Entry<String, String> e : all.entrySet()) {
                    out.onRead(e.getKey(), form.of(sanitize(e.getValue()), false, 0), false, true);
                }
            }

            private void pollDisplays(RawCapture.ExtraObserver out) {
                try {
                    DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
                    if (dm == null) {
                        return;
                    }
                    Display[] ds = dm.getDisplays();
                    if (ds == null) {
                        return;
                    }
                    out.onRead("display:count", form.of(ds.length, false, 0), true, true);
                    for (Display d : ds) {
                        DisplayMetrics m = new DisplayMetrics();
                        d.getRealMetrics(m);
                        String desc = sanitize(d.getName()) + "|s=" + d.getState() + "|" + m.widthPixels + "x" + m.heightPixels
                                + "@" + Math.round(d.getRefreshRate());
                        out.onRead("display:" + d.getDisplayId(), form.of(desc, false, 0), true, true);
                    }
                } catch (Throwable t) {
                    out.onRead("display:error", "!" + EcarxReader.describe(t), false, false);
                }
            }

            @Override
            public void pollBulk(int maxReads, RawCapture.ExtraObserver out) {
                // DimInteraction, NavSettings and DisplayManager are polled in pollFast.
            }

            @Override
            public void stop() {
                if (dimHooks != null) {
                    dimHooks.unregister();
                    dimHooks = null;
                }
                if (extraCar != null) {
                    extraCar.stop();
                    extraCar = null;
                }
                getters.clear();
            }
        };
    }

    /** Boot classpath jars and extra class names matching HUD/Navi/DIM/Zeekr/Geely/Car/SystemHMI/IPCP, read-only. */
    static void addBootClasses(Json.Obj summary, Json.Obj detail) {
        String boot = System.getenv("BOOTCLASSPATH");
        Json.Arr bootJars = Json.arr();
        Set<String> extraClasses = new TreeSet<>();
        Set<String> systemHmi = new TreeSet<>();
        Set<String> ipcp = new TreeSet<>();
        if (boot != null) {
            for (String path : boot.split(":")) {
                if (path.length() == 0) {
                    continue;
                }
                bootJars.add(path);
                String low = path.toLowerCase(java.util.Locale.US);
                if (low.contains("systemhmi")) {
                    for (String cls : Probes.dexClassNames(path)) {
                        if (systemHmi.size() < 400) {
                            systemHmi.add(cls);
                        }
                    }
                    continue;
                }
                if (low.contains("ipcp")) {
                    for (String cls : Probes.dexClassNames(path)) {
                        if (ipcp.size() < 400) {
                            ipcp.add(cls);
                        }
                    }
                    continue;
                }
                boolean interestingJar = low.contains("zeekr") || low.contains("geely") || low.contains("car")
                        || low.contains("dim") || low.contains("hud") || low.contains("navi");
                if (!interestingJar) {
                    continue;
                }
                for (String cls : Probes.dexClassNames(path)) {
                    String cl = cls.toLowerCase(java.util.Locale.US);
                    if (cl.contains("hud") || cl.contains("navi") || cl.contains("dim") || cl.contains("cluster")
                            || cl.contains("projection") || cl.contains("zeekr") || cl.contains("geely")) {
                        extraClasses.add(cls);
                        if (extraClasses.size() >= 600) {
                            break;
                        }
                    }
                }
            }
        }
        summary.put("bootJarCount", bootJars.list.size()).put("extraClassCount", extraClasses.size())
                .put("systemHmiCount", systemHmi.size()).put("ipcpCount", ipcp.size());
        detail.put("bootJars", bootJars);
        detail.put("extraClasses", toArr(extraClasses));
        detail.put("systemHmiClasses", toArr(systemHmi));
        detail.put("ipcpClasses", toArr(ipcp));
    }

    private static Json.Arr toArr(Set<String> items) {
        Json.Arr arr = Json.arr();
        for (String c : items) {
            arr.add(c);
        }
        return arr;
    }
}
