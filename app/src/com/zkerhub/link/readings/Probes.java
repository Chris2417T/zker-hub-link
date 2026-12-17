package com.zkerhub.link.readings;

import android.Manifest;
import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.InstallSourceInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.hardware.display.DisplayManager;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.StatFs;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.util.Range;
import android.util.Size;
import android.view.Display;

import java.io.File;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.TreeSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * The probe's read-only sections. Each returns a summary (always sent) and an optional detail block (sent only in
 * the "full" profile). Nothing here opens a camera, writes a vehicle value, sends network traffic, starts a service
 * or saves a file. Every section catches its own failures: a refused call is a result, not a crash.
 * Run these on a background thread (they may block for up to a few seconds), never on the main thread.
 */
final class Probes {
    static final class Result {
        final String status;
        final Json.Obj summary;
        final Json.Obj detail;

        Result(String status, Json.Obj summary, Json.Obj detail) {
            this.status = status;
            this.summary = summary;
            this.detail = detail;
        }
    }

    private Probes() {
    }

    /* ------------------------------------------------------------------ platform */

    /** System properties read one key at a time (never the full list, which holds the serial number). */
    static final String[] PROPS = {
            "ro.build.display.id", "ro.board.platform", "ro.hardware", "ro.build.type", "ro.build.version.release",
            "ro.build.version.sdk", "ro.build.version.security_patch", "ro.build.date", "ro.build.fingerprint",
            "ro.vendor.build.fingerprint", "ro.product.model", "ro.product.brand", "ro.product.device",
            "ro.product.manufacturer", "ro.product.vendor.model", "ro.product.vendor.device", "ro.soc.model",
            "ro.soc.manufacturer", "ro.boot.hardware.platform", "persist.sys.locale", "ro.zeekr.version",
            "ro.ecarx.version", "ro.build.version.incremental"};

    static Result platform(Context context) {
        Json.Obj props = Json.obj();
        for (String key : PROPS) {
            props.put(key, getprop(key));
        }
        Json.Obj build = Json.obj().put("MODEL", Build.MODEL).put("BRAND", Build.BRAND).put("DEVICE", Build.DEVICE)
                .put("MANUFACTURER", Build.MANUFACTURER).put("PRODUCT", Build.PRODUCT).put("HARDWARE", Build.HARDWARE)
                .put("BOARD", Build.BOARD).put("FINGERPRINT", Build.FINGERPRINT).put("SDK_INT", Build.VERSION.SDK_INT)
                .put("RELEASE", Build.VERSION.RELEASE).put("ABIS", Json.arrOf((Object[]) Build.SUPPORTED_ABIS));
        String display = props.get("ro.build.display.id") == null ? "" : String.valueOf(props.get("ro.build.display.id"));
        boolean spoofed = !display.isEmpty() && !display.contains(Build.DEVICE);

        Json.Obj app = Json.obj();
        ApplicationInfo info = context.getApplicationInfo();
        app.put("packageName", context.getPackageName())
                .put("processName", Application.getProcessName())
                .put("uid", android.os.Process.myUid())
                .put("sourceDir", info.sourceDir)
                .put("dataDir", info.dataDir)
                .put("nativeLibraryDir", info.nativeLibraryDir)
                .put("targetSdk", info.targetSdkVersion)
                .put("apkBytes", new File(info.sourceDir).length());
        try {
            PackageManager pm = context.getPackageManager();
            if (Build.VERSION.SDK_INT >= 30) {
                InstallSourceInfo src = pm.getInstallSourceInfo(context.getPackageName());
                app.put("installer", src.getInstallingPackageName()).put("initiator", src.getInitiatingPackageName());
            } else {
                app.put("installer", pm.getInstallerPackageName(context.getPackageName()));
            }
        } catch (Throwable t) {
            app.put("installer", "!" + EcarxReader.describe(t));
        }
        // App Lab runs apps inside a container: data paths and the stack name the host package
        String container = null;
        for (String hint : new String[] {"vlite", "puneetlj", "virtual", "parallel"}) {
            String all = (info.dataDir + " " + info.sourceDir + " " + Application.getProcessName()).toLowerCase(Locale.US);
            if (all.contains(hint)) {
                container = hint;
            }
        }
        if (container == null && classExists("com.vlite.sdk.proxy.StubService")) {
            container = "vlite (class)";
        }
        app.put("containerHint", container);

        Json.Obj summary = Json.obj()
                .put("displayId", props.get("ro.build.display.id"))
                .put("platform", props.get("ro.board.platform"))
                .put("android", Build.VERSION.RELEASE + " / API " + Build.VERSION.SDK_INT)
                .put("buildModelReported", Build.MANUFACTURER + " " + Build.MODEL)
                .put("buildLooksSpoofed", spoofed)
                .put("container", container)
                .put("installer", app.get("installer"))
                .put("apkBytes", app.get("apkBytes"))
                .put("abis", build.get("ABIS"))
                .put("locale", Locale.getDefault().toString())
                .put("timezone", TimeZone.getDefault().getID());
        return new Result("ok", summary, Json.obj().put("props", props).put("build", build).put("app", app)
                .put("packages", packages(context)));
    }

    /** OEM and container packages visible to this app (Android 11+ hides others; the manifest queries these). */
    static final String[] KNOWN_PACKAGES = {
            "com.vlite.sdk", "com.puneetlj.box", "com.geely.pma.settings", "com.zeekr.coreservice",
            "com.ecarx.xsf.carservice", "com.ecarx.applab", "com.zeekr.applab", "com.android.car",
            "com.google.android.projection.gearhead", "com.android.car.settings"};

    private static Json.Obj packages(Context context) {
        Json.Obj known = Json.obj();
        PackageManager pm = context.getPackageManager();
        for (String name : KNOWN_PACKAGES) {
            try {
                PackageInfo p = pm.getPackageInfo(name, 0);
                known.put(name, p.versionName == null ? "present" : p.versionName);
            } catch (PackageManager.NameNotFoundException e) {
                known.put(name, null);
            } catch (Throwable t) {
                known.put(name, "!" + EcarxReader.describe(t));
            }
        }
        Json.Arr oem = Json.arr();
        int visible = 0;
        int userMatching = 0;
        try {
            List<PackageInfo> all = pm.getInstalledPackages(0);
            visible = all.size();
            Set<String> names = new TreeSet<>();
            for (PackageInfo p : all) {
                if (p.packageName.matches("(?i).*(zeekr|ecarx|geely|vlite|lynk|flyme|applab).*")) {
                    // With QUERY_ALL_PACKAGES every app is visible: only system apps are named, others are counted
                    if (isSystem(p.applicationInfo)) {
                        names.add(p.packageName);
                    } else {
                        userMatching++;
                    }
                }
            }
            for (String n : names) {
                oem.add(n);
            }
        } catch (Throwable t) {
            oem.add("!" + EcarxReader.describe(t));
        }
        return Json.obj().put("known", known).put("visibleCount", visible).put("oemVisible", oem)
                .put("oemUserInstalledCount", userMatching);
    }

    static boolean isSystem(ApplicationInfo info) {
        return info != null && (info.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
    }

    /* ------------------------------------------------------------------ device */

    static Result device(Context context) {
        Json.Obj summary = Json.obj();
        Json.Obj detail = Json.obj();

        long elapsed = SystemClock.elapsedRealtime();
        long uptime = SystemClock.uptimeMillis();
        summary.put("sleepSinceBootMin", (elapsed - uptime) / 60000)
                .put("awakeSinceBootMin", uptime / 60000)
                .put("bootAgoMin", elapsed / 60000);

        Json.Arr displays = Json.arr();
        try {
            DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
            for (Display d : dm.getDisplays()) {
                android.util.DisplayMetrics m = new android.util.DisplayMetrics();
                d.getRealMetrics(m);
                displays.add(Json.obj().put("id", d.getDisplayId()).put("name", d.getName())
                        .put("size", m.widthPixels + "x" + m.heightPixels).put("densityDpi", m.densityDpi)
                        .put("refreshHz", d.getRefreshRate()).put("state", d.getState()));
            }
        } catch (Throwable t) {
            displays.add("!" + EcarxReader.describe(t));
        }
        summary.put("displays", displays);

        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            summary.put("memTotalMb", mi.totalMem / 1048576).put("memAvailMb", mi.availMem / 1048576)
                    .put("memLow", mi.lowMemory).put("appHeapMb", am.getMemoryClass())
                    .put("lowRamDevice", am.isLowRamDevice());
        } catch (Throwable t) {
            summary.put("memory", "!" + EcarxReader.describe(t));
        }

        try {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            summary.put("interactive", pm.isInteractive()).put("powerSave", pm.isPowerSaveMode())
                    .put("batteryOptimisationExempt", pm.isIgnoringBatteryOptimizations(context.getPackageName()));
            if (Build.VERSION.SDK_INT >= 29) {
                summary.put("thermalStatus", pm.getCurrentThermalStatus());
            }
            if (Build.VERSION.SDK_INT >= 30) {
                summary.put("thermalHeadroom10s", pm.getThermalHeadroom(10));
            }
        } catch (Throwable t) {
            summary.put("power", "!" + EcarxReader.describe(t));
        }

        Json.Arr volumes = Json.arr();
        try {
            StatFs data = new StatFs(context.getFilesDir().getAbsolutePath());
            summary.put("dataFreeGb", data.getAvailableBytes() / 1e9).put("dataTotalGb", data.getTotalBytes() / 1e9);
            StorageManager sm = (StorageManager) context.getSystemService(Context.STORAGE_SERVICE);
            for (StorageVolume v : sm.getStorageVolumes()) {
                volumes.add(Json.obj().put("description", v.getDescription(context)).put("primary", v.isPrimary())
                        .put("removable", v.isRemovable()).put("emulated", v.isEmulated()).put("state", v.getState()));
            }
        } catch (Throwable t) {
            volumes.add("!" + EcarxReader.describe(t));
        }
        summary.put("storageVolumes", volumes);

        summary.put("network", network(context));

        Json.Arr sensors = Json.arr();
        try {
            SensorManager sm = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
            for (Sensor s : sm.getSensorList(Sensor.TYPE_ALL)) {
                sensors.add(s.getType() + " " + s.getStringType() + " | " + s.getName());
            }
        } catch (Throwable t) {
            sensors.add("!" + EcarxReader.describe(t));
        }
        summary.put("sensorCount", sensors.size());
        detail.put("sensors", sensors);

        summary.put("androidCarClass", classExists("android.car.Car"))
                .put("carPowertrainPermission", granted(context, "android.car.permission.CAR_POWERTRAIN"))
                .put("carSpeedPermission", granted(context, "android.car.permission.CAR_SPEED"))
                .put("cameraPermission", granted(context, Manifest.permission.CAMERA));
        return new Result("ok", summary, detail);
    }

    /** Interfaces, transports and address kinds. No traffic is sent; MAC addresses are never read. */
    private static Json.Obj network(Context context) {
        Json.Obj out = Json.obj();
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network active = cm.getActiveNetwork();
            out.put("activeNetwork", active != null);
            Json.Arr nets = Json.arr();
            for (Network n : cm.getAllNetworks()) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(n);
                LinkProperties lp = cm.getLinkProperties(n);
                Json.Obj o = Json.obj().put("active", n.equals(active));
                if (caps != null) {
                    Json.Arr transports = Json.arr();
                    String[] names = {"cellular", "wifi", "bluetooth", "ethernet", "vpn"};
                    for (int t = 0; t < names.length; t++) {
                        if (caps.hasTransport(t)) {
                            transports.add(names[t]);
                        }
                    }
                    if (n.equals(active)) {
                        // Which link an app's traffic would use by default (Wi-Fi client vs the car's 4G)
                        out.put("defaultTransports", transports);
                    }
                    o.put("transports", transports)
                            .put("internet", caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
                            .put("validated", caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
                            .put("notMetered", caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
                            .put("downKbps", caps.getLinkDownstreamBandwidthKbps())
                            .put("upKbps", caps.getLinkUpstreamBandwidthKbps());
                }
                if (lp != null) {
                    o.put("interface", lp.getInterfaceName());
                    Json.Arr addrs = Json.arr();
                    for (LinkAddress la : lp.getLinkAddresses()) {
                        addrs.add(addressKind(la.getAddress()));
                    }
                    o.put("addresses", addrs).put("dnsCount", lp.getDnsServers().size());
                }
                nets.add(o);
            }
            out.put("networks", nets);
        } catch (Throwable t) {
            out.put("connectivity", "!" + EcarxReader.describe(t));
        }
        Json.Arr ifaces = Json.arr();
        try {
            Enumeration<NetworkInterface> e = NetworkInterface.getNetworkInterfaces();
            if (e != null) {
                for (NetworkInterface ni : Collections.list(e)) {
                    if (ni.isUp()) {
                        ifaces.add(ni.getName() + (ni.isLoopback() ? " (loopback)" : "") + (ni.isVirtual() ? " (virtual)" : ""));
                    }
                }
            }
        } catch (Throwable t) {
            ifaces.add("!" + EcarxReader.describe(t));
        }
        out.put("interfacesUp", ifaces);
        return out;
    }

    /** IPv4 private addresses are kept (they are LAN-local); anything else is reduced to its kind. */
    static String addressKind(InetAddress a) {
        if (a == null) {
            return null;
        }
        if (a instanceof Inet4Address) {
            if (a.isLoopbackAddress()) {
                return "ipv4 loopback";
            }
            if (a.isSiteLocalAddress()) {
                return "ipv4 private " + a.getHostAddress();
            }
            if (a.isLinkLocalAddress()) {
                return "ipv4 link-local";
            }
            return "ipv4 public";
        }
        if (a.isLoopbackAddress()) {
            return "ipv6 loopback";
        }
        if (a.isLinkLocalAddress()) {
            return "ipv6 link-local";
        }
        return "ipv6 global";
    }

    /* ------------------------------------------------------------------ cameras */

    /** Sizes that identify the App Lab surround composite (portrait and landscape layouts). */
    static boolean isCompositeSize(int w, int h) {
        return (w == 1280 && h == 5140) || (w == 5120 && h == 1280);
    }

    /**
     * Camera metadata and the availability-callback replay. Never opens a camera: registering an availability
     * callback replays the camera service's cached state to the app and opens nothing (AOSP 12 CameraManager).
     */
    static Result cameras(Context context, HandlerThread thread) {
        CameraManager cm = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
        if (cm == null) {
            return new Result("error", Json.obj().put("error", "no camera service"), null);
        }
        Json.Obj summary = Json.obj().put("permission", granted(context, Manifest.permission.CAMERA));
        Json.Obj detail = Json.obj();
        String[] ids;
        try {
            ids = cm.getCameraIdList();
        } catch (Throwable t) {
            return new Result("error", summary.put("error", EcarxReader.describe(t)), null);
        }
        summary.put("ids", Json.arrOf((Object[]) ids));
        String composite = null;
        Json.Arr brief = Json.arr();
        for (String id : ids) {
            Json.Obj cam = Json.obj();
            Json.Obj b = Json.obj().put("id", id);
            try {
                CameraCharacteristics c = cm.getCameraCharacteristics(id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                Integer level = c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL);
                b.put("facing", facingName(facing)).put("level", level);
                cam.put("facing", facingName(facing)).put("hardwareLevel", level)
                        .put("sensorOrientation", c.get(CameraCharacteristics.SENSOR_ORIENTATION))
                        .put("capabilities", intArr(c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)))
                        .put("keyCount", c.getKeys().size())
                        .put("physicalIds", Json.arrOf(c.getPhysicalCameraIds().toArray()));
                if (Build.VERSION.SDK_INT >= 29) {
                    cam.put("keysNeedingPermission", c.getKeysNeedingPermission().size());
                }
                Range<Integer>[] fps = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
                Json.Arr fpsArr = Json.arr();
                if (fps != null) {
                    for (Range<Integer> r : fps) {
                        fpsArr.add(r.getLower() + "-" + r.getUpper());
                    }
                }
                cam.put("fpsRanges", fpsArr);
                b.put("fps", fpsArr);
                StreamConfigurationMap map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                if (map != null) {
                    Json.Obj formats = Json.obj();
                    for (int f : map.getOutputFormats()) {
                        formats.put(formatName(f), sizes(map.getOutputSizes(f)));
                    }
                    Size[] st = map.getOutputSizes(SurfaceTexture.class);
                    formats.put("SurfaceTexture", sizes(st));
                    cam.put("outputs", formats);
                    Size largest = null;
                    if (st != null) {
                        for (Size s : st) {
                            if (isCompositeSize(s.getWidth(), s.getHeight()) && composite == null) {
                                composite = id;
                                summary.put("compositeSize", s.getWidth() + "x" + s.getHeight());
                            }
                            if (largest == null || (long) s.getWidth() * s.getHeight() > (long) largest.getWidth() * largest.getHeight()) {
                                largest = s;
                            }
                        }
                    }
                    b.put("largestSurfaceTexture", largest == null ? null : largest.getWidth() + "x" + largest.getHeight());
                    b.put("surfaceTextureSizes", st == null ? 0 : st.length);
                }
            } catch (Throwable t) {
                b.put("error", EcarxReader.describe(t));
                cam.put("error", EcarxReader.describe(t));
            }
            brief.add(b);
            detail.put("camera" + id, cam);
        }
        summary.put("cameras", brief).put("compositeId", composite);

        if (Build.VERSION.SDK_INT >= 30) {
            try {
                Json.Arr sets = Json.arr();
                for (Set<String> s : cm.getConcurrentCameraIds()) {
                    sets.add(Json.arrOf(s.toArray()));
                }
                summary.put("concurrentSets", sets);
            } catch (Throwable t) {
                summary.put("concurrentSets", "!" + EcarxReader.describe(t));
            }
        }
        summary.put("availability", availabilityReplay(cm, thread));
        return new Result("ok", summary, detail);
    }

    /** Registers, collects the replay, unregisters. The latch fires after the replay posts on the same handler. */
    static Json.Obj availabilityReplay(CameraManager cm, HandlerThread thread) {
        final Json.Obj states = Json.obj();
        final List<String> order = Collections.synchronizedList(new ArrayList<String>());
        Handler handler = new Handler(thread.getLooper());
        CameraManager.AvailabilityCallback cb = new CameraManager.AvailabilityCallback() {
            @Override
            public void onCameraAvailable(String cameraId) {
                synchronized (states) {
                    states.put(cameraId, "available");
                }
                order.add(cameraId + "=available");
            }

            @Override
            public void onCameraUnavailable(String cameraId) {
                synchronized (states) {
                    states.put(cameraId, "unavailable");
                }
                order.add(cameraId + "=unavailable");
            }
        };
        final CountDownLatch done = new CountDownLatch(1);
        try {
            cm.registerAvailabilityCallback(cb, handler);
            handler.post(new Runnable() {
                @Override
                public void run() {
                    done.countDown();
                }
            });
            done.await(3, TimeUnit.SECONDS);
        } catch (Throwable t) {
            states.put("error", EcarxReader.describe(t));
        } finally {
            try {
                cm.unregisterAvailabilityCallback(cb);
            } catch (Throwable ignored) {
                // already gone
            }
        }
        synchronized (states) {
            return Json.obj().put("states", states).put("replayCount", order.size());
        }
    }

    /* ------------------------------------------------------------------ codecs */

    static final String[] VIDEO_TYPES = {"video/avc", "video/hevc", "video/x-vnd.on2.vp8", "video/x-vnd.on2.vp9", "video/av01"};
    static final int[][] TEST_SIZES = {{1280, 720}, {1280, 1280}, {1920, 1080}, {2560, 2560}, {1280, 5140}};

    static Result codecs() {
        Json.Obj summary = Json.obj();
        Json.Arr all = Json.arr();
        try {
            MediaCodecInfo[] infos = new MediaCodecList(MediaCodecList.ALL_CODECS).getCodecInfos();
            for (String type : VIDEO_TYPES) {
                Json.Arr encoders = Json.arr();
                for (MediaCodecInfo info : infos) {
                    if (!info.isEncoder() || !supports(info, type)) {
                        continue;
                    }
                    Json.Obj e = Json.obj().put("name", info.getName());
                    if (Build.VERSION.SDK_INT >= 29) {
                        e.put("hardware", info.isHardwareAccelerated()).put("softwareOnly", info.isSoftwareOnly())
                                .put("vendor", info.isVendor());
                    }
                    try {
                        MediaCodecInfo.CodecCapabilities caps = info.getCapabilitiesForType(type);
                        MediaCodecInfo.VideoCapabilities v = caps.getVideoCapabilities();
                        e.put("maxInstances", caps.getMaxSupportedInstances());
                        if (v != null) {
                            e.put("widths", v.getSupportedWidths().toString()).put("heights", v.getSupportedHeights().toString())
                                    .put("bitrate", v.getBitrateRange().toString())
                                    .put("align", v.getWidthAlignment() + "x" + v.getHeightAlignment());
                            Json.Obj sizes = Json.obj();
                            for (int[] s : TEST_SIZES) {
                                String key = s[0] + "x" + s[1];
                                if (!v.isSizeSupported(s[0], s[1])) {
                                    sizes.put(key, false);
                                    continue;
                                }
                                Range<Double> fps = null;
                                try {
                                    fps = v.getAchievableFrameRatesFor(s[0], s[1]);
                                } catch (Throwable ignored) {
                                    // not published by this codec
                                }
                                sizes.put(key, fps == null ? "yes" : "yes, " + fps);
                            }
                            e.put("sizes", sizes);
                        }
                        boolean surfaceInput = false;
                        for (int cf : caps.colorFormats) {
                            if (cf == MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface) {
                                surfaceInput = true;
                            }
                        }
                        e.put("surfaceInput", surfaceInput);
                        Json.Arr profiles = Json.arr();
                        for (MediaCodecInfo.CodecProfileLevel pl : caps.profileLevels) {
                            profiles.add(pl.profile + "/" + pl.level);
                        }
                        e.put("profileLevels", profiles);
                    } catch (Throwable t) {
                        e.put("error", EcarxReader.describe(t));
                    }
                    encoders.add(e);
                }
                summary.put(type, encoders);
            }
            for (MediaCodecInfo info : infos) {
                all.add((info.isEncoder() ? "enc " : "dec ") + info.getName() + " " + Json.arrOf((Object[]) info.getSupportedTypes()));
            }
        } catch (Throwable t) {
            return new Result("error", Json.obj().put("error", EcarxReader.describe(t)), null);
        }
        return new Result("ok", summary, Json.obj().put("allCodecs", all));
    }

    private static boolean supports(MediaCodecInfo info, String type) {
        for (String t : info.getSupportedTypes()) {
            if (t.equalsIgnoreCase(type)) {
                return true;
            }
        }
        return false;
    }

    /* ------------------------------------------------------------------ GL */

    /** Off-screen 1x1 pbuffer context: version strings and extensions, then everything is released. */
    static Result gl() {
        EGLDisplay display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        EGLContext ctx = EGL14.EGL_NO_CONTEXT;
        EGLSurface surface = EGL14.EGL_NO_SURFACE;
        Json.Obj summary = Json.obj();
        Json.Obj detail = Json.obj();
        try {
            int[] version = new int[2];
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
                return new Result("error", summary.put("error", "eglInitialize failed"), null);
            }
            summary.put("egl", version[0] + "." + version[1]);
            String eglExt = EGL14.eglQueryString(display, EGL14.EGL_EXTENSIONS);
            EGLConfig[] configs = new EGLConfig[1];
            int[] num = new int[1];
            int[] attribs = {EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE,
                    EGL14.EGL_PBUFFER_BIT, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_NONE};
            if (!EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, num, 0) || num[0] == 0) {
                return new Result("error", summary.put("error", "no EGL config"), null);
            }
            ctx = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                    new int[] {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
            surface = EGL14.eglCreatePbufferSurface(display, configs[0], new int[] {EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
            EGL14.eglMakeCurrent(display, surface, surface, ctx);
            String ext = GLES20.glGetString(GLES20.GL_EXTENSIONS);
            summary.put("vendor", GLES20.glGetString(GLES20.GL_VENDOR))
                    .put("renderer", GLES20.glGetString(GLES20.GL_RENDERER))
                    .put("version", GLES20.glGetString(GLES20.GL_VERSION))
                    .put("oesExternalImage", ext != null && ext.contains("GL_OES_EGL_image_external"))
                    .put("eglAndroidRecordable", eglExt != null && eglExt.contains("EGL_ANDROID_recordable"));
            int[] maxTex = new int[1];
            GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTex, 0);
            summary.put("maxTextureSize", maxTex[0]);
            detail.put("glExtensions", ext).put("eglExtensions", eglExt);
            return new Result("ok", summary, detail);
        } catch (Throwable t) {
            return new Result("error", summary.put("error", EcarxReader.describe(t)), null);
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (surface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(display, surface);
            }
            if (ctx != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(display, ctx);
            }
            EGL14.eglTerminate(display);
        }
    }

    /* ------------------------------------------------------------------ vehicle */

    /** One-shot reads of the known signals, plus how the connection went. */
    static Result vehicleSignals(EcarxReader reader, Context context) {
        if (!reader.connected()) {
            reader.connect(context);
        }
        Json.Obj summary = Json.obj().put("status", reader.status()).put("connectMs", reader.connectMs());
        if (!reader.connected()) {
            return new Result("error", summary, null);
        }
        Json.Obj values = Json.obj();
        for (VehicleSignals.Signal s : VehicleSignals.ALL) {
            EcarxReader.Reading r = s.read(reader);
            values.put(s.key, Json.obj().put("endpoint", s.endpoint()).put("value", r.ok() ? r.value : null)
                    .put("error", r.error).put("us", r.micros));
        }
        summary.put("values", values);
        Json.Obj detail = Json.obj();
        for (VehicleSignals.Signal s : VehicleSignals.ALL) {
            detail.put(s.key, s.note);
        }
        return new Result("ok", summary, Json.obj().put("meaning", detail));
    }

    /** Constant names never read for value (privacy), even when they look charging-related. */
    static final Pattern PRIVATE_NAME = Pattern.compile("(?i)(VIN|SERIAL|PHONE|ACCOUNT|USER|NAME|ADDRESS|LOCATION|GPS|LAT|LON|MAC|IMEI|ICCID|PLATE)");
    /**
     * Whole-word privacy filter for ECARX constant names (raw-capture spec §7): a name is private when one of its underscore-separated
     * words is on this list, or it is one of the exact location names. The substring filter {@link #PRIVATE_NAME} stays for Android keys.
     */
    static final java.util.Set<String> PRIVATE_WORDS = Collections.unmodifiableSet(new java.util.HashSet<>(java.util.Arrays.asList(
            "VIN", "SERIAL", "SN", "PHONE", "ACCOUNT", "USER", "USERNAME", "NAME", "ADDRESS", "LOCATION", "GPS", "GNSS", "LAT", "LATITUDE",
            "LON", "LNG", "LONGITUDE", "MAC", "IMEI", "IMSI", "ICCID", "PLATE", "PASSWORD", "PIN", "COORD", "COORDS")));
    /** Route and position names that carry a place without a private word in them (full constant names). */
    static final java.util.Set<String> PRIVATE_EXACT = Collections.unmodifiableSet(new java.util.HashSet<>(java.util.Arrays.asList(
            "SETTING_FUNC_EGOCAR_POSITION_CITY", "SETTING_FUNC_NAVI_POSITION_OF_DEST_INFO_BC", "SETTING_FUNC_HZN_PROF_LONG",
            "SETTING_FUNC_HZN_PROF_LONG_LR", "LOCATION_LOCATION_EHP_HZNPROFLONG", "SETTING_FUNC_MR_NAVI_ROUTE",
            "SETTING_FUNC_NAVIGATION_ROUTE_INF", "SETTING_FUNC_COMMUTING_ROUTES_INFO", "SETTING_FUNC_FAVORITE_ROUTE_INFO_UPDATE_INF",
            "SETTING_FUNC_MEMORY_ROUTE_STATUS_INFO", "SETTING_FUNC_CUSTOMER_INF")));

    /** True for an ECARX constant name that is never read (one rule for the catalogue, both sweeps, Every value and the raw capture). */
    static boolean isPrivateConstant(String constantName) {
        if (constantName == null) {
            return true;
        }
        if (PRIVATE_EXACT.contains(constantName)) {
            return true;
        }
        String upper = constantName.toUpperCase(Locale.US);
        boolean acceleration = false;
        boolean ehp = upper.startsWith("LOCATION_LOCATION_EHP_");
        boolean other = false;
        boolean latLon = false;
        for (String word : upper.split("_")) {
            if (word.equals("ACCELERATION")) {
                acceleration = true;
            } else if (word.equals("LAT") || word.equals("LON")) {
                latLon = true;
            } else if (word.equals("LOCATION") && ehp) {
                // ILocation ADASIS Electronic Horizon prefix (speed limits, slope, curvature); HZNPROFLONG stays in PRIVATE_EXACT
            } else if (PRIVATE_WORDS.contains(word)) {
                other = true;
            }
        }
        return other || latLon && !acceleration;
    }

    /** Ids that have at least one private-looking constant name: never read, whatever else they are called (from the last catalogue). */
    static volatile Set<Integer> privateIds = Collections.emptySet();

    /** Name tokens that make a constant a charging-limit candidate. */
    static final Pattern CHARGE_TOKEN = Pattern.compile("(?i)^(CHARG\\w*|CURRENT|CURR|AC|LIMIT|AMP\\w*|OBC|EVSE)$");
    static final int MAX_CANDIDATES = 80;
    static final int MAX_CONSTANTS = 30000;
    /** Charging-domain IDs watched during the AC step; each read is well under a millisecond. */
    static final int MAX_CHARGE_DOMAIN = 300;

    static boolean isChargeCandidate(String constantName) {
        if (isPrivateConstant(constantName)) {
            return false;
        }
        boolean charge = false;
        boolean currentOrLimit = false;
        for (String token : constantName.split("_")) {
            if (CHARGE_TOKEN.matcher(token).matches()) {
                String t = token.toUpperCase(Locale.US);
                if (t.startsWith("CHARG") || t.equals("OBC") || t.equals("EVSE") || t.equals("AC")) {
                    charge = true;
                } else {
                    currentOrLimit = true;
                }
            }
        }
        return charge && currentOrLimit;
    }

    /**
     * The adaptapi catalogue: class and interface names from the ECARX boot jar, the constant names and values in its
     * interfaces, the methods of the three objects we use (names only, write-like ones flagged and never called),
     * and one-shot reads of the charging-limit candidates. Read-only: nothing is invoked except EcarxReader getters.
     */
    static Result ecarxCatalogue(EcarxReader reader, Context context) {
        if (!reader.connected()) {
            reader.connect(context);
        }
        Json.Obj summary = Json.obj().put("status", reader.status());
        Json.Obj detail = Json.obj();

        Json.Obj methods = Json.obj();
        int writeLike = 0;
        Object[][] targets = {{"car", reader.carObject()}, {"function", reader.functionObject()}, {"sensor", reader.sensorObject()},
                {"carInfo", reader.carInfoObject()}};
        for (Object[] t : targets) {
            if (t[1] == null) {
                continue;
            }
            Json.Arr list = Json.arr();
            Set<String> seen = new TreeSet<>();
            for (String signature : ReflectGate.signatures(t[1].getClass())) {
                StringBuilder sig = new StringBuilder(signature);
                if (EcarxReader.FORBIDDEN.matcher(signature.substring(0, signature.indexOf('('))).find()) {
                    sig.append(" [write-like, never called]");
                    writeLike++;
                }
                seen.add(sig.toString());
            }
            for (String s : seen) {
                list.add(s);
            }
            methods.put(t[0] + " " + t[1].getClass().getName(), list);
        }
        summary.put("methodCount", methods.size() == 0 ? 0 : countAll(methods)).put("writeLikeMethods", writeLike);
        detail.put("methods", methods);
        detail.put("carInfo", carInfoFacts(reader));

        String boot = System.getenv("BOOTCLASSPATH");
        Json.Arr jars = Json.arr();
        List<String> classNames = new ArrayList<>();
        if (boot != null) {
            for (String path : boot.split(":")) {
                if (path.toLowerCase(Locale.US).contains("ecarx") || path.toLowerCase(Locale.US).contains("adaptapi")) {
                    jars.add(path);
                    classNames.addAll(dexClassNames(path));
                }
            }
        }
        summary.put("ecarxJars", jars).put("classCount", classNames.size());

        Json.Obj constants = Json.obj();
        List<Object[]> candidates = new ArrayList<>();
        List<String> chargeDomain = new ArrayList<>();
        List<Object[]> readings = new ArrayList<>();
        int constantCount = 0;
        int interfaces = 0;
        UnnamedScan.Named namedIds = new UnnamedScan.Named();
        Set<Integer> privIds = new java.util.HashSet<>();
        long deadline = SystemClock.elapsedRealtime() + 15_000;
        for (String name : classNames) {
            if (!ReflectGate.nameAllowed(name) || !name.startsWith("com.ecarx.") || constantCount >= MAX_CONSTANTS || SystemClock.elapsedRealtime() > deadline) {
                continue;
            }
            Class<?> c;
            try {
                c = ReflectGate.load(name);
            } catch (ClassNotFoundException | LinkageError t) {
                continue;
            }
            if (!c.isInterface()) {
                continue;   // only interface constants: no static initialisers run
            }
            interfaces++;
            Json.Obj fields = Json.obj();
            for (ReflectGate.IntConstant f : ReflectGate.intConstants(c)) {
                int v = f.value;
                fields.put(f.name, VehicleSignals.hex(v));
                constantCount++;
                // Every name counts here, private-looking ones too: the unnamed scan must not ask about them as "unnamed"
                namedIds.all.add(v);
                if (isReadingName(f.name)) {
                    (f.name.startsWith("SENSOR_TYPE_") ? namedIds.sensors : namedIds.functions).add(v);
                }
                if (isChargeCandidate(f.name) && candidates.size() < MAX_CANDIDATES) {
                    candidates.add(new Object[] {c.getSimpleName() + "." + f.name, v});
                }
                if (isReadingName(f.name) && isPrivateConstant(f.name)) {
                    privIds.add(v);
                }
                if (isReadingName(f.name) && !isPrivateConstant(f.name)) {
                    readings.add(new Object[] {c.getSimpleName() + "." + f.name, v, f.name.startsWith("SENSOR_TYPE_")});
                }
                String hex = VehicleSignals.hex(v);
                if (isChargeDomain(v) && !isPrivateConstant(f.name)
                        && chargeDomain.size() < MAX_CHARGE_DOMAIN && !chargeDomain.contains(hex)) {
                    chargeDomain.add(hex);
                }
            }
            if (fields.size() > 0) {
                constants.put(name, fields);
            }
        }
        summary.put("interfaceCount", interfaces).put("constantCount", constantCount).put("readingIdCount", readings.size());
        detail.put("constants", constants);
        listedReadings = Collections.unmodifiableList(readings);
        named = namedIds;
        privateIds = Collections.unmodifiableSet(privIds);

        Json.Arr candidateReads = Json.arr();
        if (reader.connected()) {
            for (Object[] cand : candidates) {
                int id = (Integer) cand[1];
                EcarxReader.Reading fn = reader.function(id);
                EcarxReader.Reading cz = reader.customize(id, EcarxReader.ZONE_GLOBAL);
                candidateReads.add(Json.obj().put("name", cand[0]).put("id", VehicleSignals.hex(id))
                        .put("function", fn.text()).put("customize", cz.text()));
            }
        }
        summary.put("chargeCandidates", candidateReads).put("chargeDomainCount", chargeDomain.size());
        // Kept in the summary so the guided AC step can watch them even in the summary profile
        summary.put("chargeDomainIds", Json.arrOf(chargeDomain.toArray()));
        DimProbe.addBootClasses(summary, detail);
        detail.put("dimAndCar", DimProbe.probeDim(context));
        return new Result(classNames.isEmpty() && methods.size() == 0 ? "error" : "ok", summary, detail);
    }

    /** The four float facts of the car info manager (CP32): ICarInfo ids, never read before through this route. */
    private static final String[] CAR_INFO_NAMES = {"FLT_INFO_EV_BATTERY_CAPACITY", "FLT_INFO_FUEL_CAPACITY", "FLT_INFO_VEHICLE_WEIGHT", "FLT_INFO_MAX_LIMITED_SPEED"};
    private static final int[] CAR_INFO_IDS = {0x200200, 0x200100, 0x200300, 0x200400};

    /** Value or error of {@code getCarInfoFloat(id)} for each of the four ids; a missing manager or getter is stated in the entry, never a crash. */
    static Json.Obj carInfoFacts(EcarxReader reader) {
        Json.Obj out = Json.obj();
        for (int i = 0; i < CAR_INFO_IDS.length; i++) {
            Json.Obj entry = Json.obj().put("id", VehicleSignals.hex(CAR_INFO_IDS[i]));
            try {
                entry.put("value", reader.carInfoFloat(CAR_INFO_IDS[i]).text());
            } catch (Throwable t) {
                entry.put("value", EcarxReader.describe(t));
            }
            out.put(CAR_INFO_NAMES[i], entry);
        }
        return out;
    }

    /** IDs ("0x…" strings) from a catalogue array, for the guided watch. Unparseable entries are skipped. */
    static List<Integer> idList(Object hexArray) {
        List<Integer> out = new ArrayList<>();
        if (!(hexArray instanceof Json.Arr)) {
            return out;
        }
        for (Object o : ((Json.Arr) hexArray).list) {
            Object id = o instanceof Json.Obj ? ((Json.Obj) o).get("id") : o;
            if (id != null && id.toString().matches("0x[0-9A-Fa-f]{1,8}")) {
                int v = (int) Long.parseLong(id.toString().substring(2), 16);
                if (!out.contains(v)) {
                    out.add(v);
                }
            }
        }
        return out;
    }

    /** Constant names that are reading IDs (function or sensor), as opposed to value meanings such as GEAR_PARK. */
    static boolean isReadingName(String constantName) {
        return READING_NAME.matcher(constantName).find();
    }

    static final Pattern READING_NAME = Pattern.compile(
            "(^|_)FUNC_|^SENSOR_TYPE_|^LOCATION_LOCATION_EHP_|^SETTING_ADAS_|^HUD_ADJUST_STATE$");
    /**
     * Upper bounds for the support check, so it can never run long on the car. It checks every listed ID unless the
     * time budget or the memory ceiling (stored values, successful or not) stops it first.
     */
    static final int SUPPORT_CEILING = 6000;
    static final int MAX_ZONES = 16;
    static final long SUPPORT_BUDGET_MS = 60_000;
    /** Explore watches at most this many values, so its 500 ms poll doesn't grow with the support check. */
    static final int MAX_EXPLORE_WATCHES = 3000;

    /** Reading IDs from the last catalogue: {"Class.NAME", int id, Boolean sensor}. Private-looking names are left out. */
    static volatile List<Object[]> listedReadings = Collections.emptyList();
    /** Every value the support check could read, for the Explore step to watch. */
    static volatile List<VehicleSignals.Signal> readable = Collections.emptyList();
    /** Every constant the last catalogue named, for the unnamed-ID scan. Never feeds a watch or {@link #readable}. */
    static volatile UnnamedScan.Named named = new UnnamedScan.Named();

    /**
     * Which of the listed reading IDs this car supports (the car's own isFunctionSupported / isSensorSupported answer),
     * then one read of each supported one: per zone where the function has zones, otherwise as an integer, plus a
     * float when the integer says "not available". Read-only: only EcarxReader getters and support queries. Checks
     * every listed ID unless {@link #SUPPORT_BUDGET_MS} or {@link #SUPPORT_CEILING} stops it ({@code stoppedBy}).
     */
    static Result supported(EcarxReader reader, Context context) {
        if (!reader.connected()) {
            reader.connect(context);
        }
        Json.Obj summary = Json.obj().put("status", reader.status());
        List<Object[]> listed = listedReadings;
        summary.put("listed", listed.size());
        if (!reader.connected() || listed.isEmpty()) {
            summary.put("error", listed.isEmpty() ? "run the catalogue first" : "vehicle interface not connected");
            return new Result("error", summary, null);
        }
        final EcarxReader car = reader;
        SupportSource source = new SupportSource() {
            @Override
            public EcarxReader.Reading supported(boolean sensor, int id) {
                return sensor ? car.sensorSupported(id) : car.functionSupported(id);
            }

            @Override
            public int[] zones(int id) {
                return car.functionZones(id);
            }

            @Override
            public EcarxReader.Reading read(VehicleSignals.Signal s) {
                return s.read(car);
            }
        };
        GuidedSession.Clock clock = new GuidedSession.Clock() {
            @Override
            public long now() {
                return SystemClock.elapsedRealtime();
            }
        };
        long start = clock.now();
        SupportRun run = checkSupport(listed, source, clock, SUPPORT_BUDGET_MS, SUPPORT_CEILING);
        readable = Collections.unmodifiableList(run.found);
        summary.put("listed", uniqueIds(listed)).put("listedTotal", listed.size());
        summary.put("checked", run.checked).put("supported", run.supportedCount).put("readable", run.found.size())
                .put("supportAnswers", run.statusCounts).put("supportedByClass", run.byClass)
                .put("elapsedMs", clock.now() - start).put("stoppedEarly", run.stoppedBy != null);
        if (run.stoppedBy != null) {
            summary.put("stoppedBy", run.stoppedBy);
        }
        return new Result("ok", summary, Json.obj().put("readings", run.rows));
    }

    /** What the support check asks of the car, so its stop logic can run against a fake. */
    interface SupportSource {
        EcarxReader.Reading supported(boolean sensor, int id);

        int[] zones(int id);

        EcarxReader.Reading read(VehicleSignals.Signal s);
    }

    /** The outcome of one support check. {@code stoppedBy} is {@code "time"}, {@code "ceiling"} or null (every ID checked). */
    static final class SupportRun {
        final Json.Obj statusCounts = Json.obj();
        final Json.Obj byClass = Json.obj();
        final Json.Arr rows = Json.arr();
        final List<VehicleSignals.Signal> found = new ArrayList<>();
        int checked;
        int supportedCount;
        /** Values stored in the rows, successful or not. */
        int stored;
        String stoppedBy;
    }

    /** Unique IDs in a listing: the same number under two names counts once; a sensor and a function are separate. */
    static int uniqueIds(List<Object[]> listed) {
        Set<String> ids = new TreeSet<>();
        for (Object[] l : listed) {
            ids.add(((Boolean) l[2] ? "s" : "f") + (Integer) l[1]);
        }
        return ids.size();
    }

    /**
     * The float read is only worth making when the plain read says "not available" (255, -1, null) or failed:
     * charging floats such as work current read 255 as a plain value. Anything else, including 255.0, skips it.
     */
    static boolean needsFloat(EcarxReader.Reading plain) {
        if (!plain.ok() || plain.value == null) {
            return true;
        }
        String v = plain.value.trim();
        return v.equals("255") || v.equals("-1") || v.equals("null");
    }

    /**
     * Checks every unique listed ID, stopping only at the time budget or when {@code ceiling} values are stored (a
     * partway ID counts as stopped by the ceiling). Pure: the car and the clock are passed in.
     */
    static SupportRun checkSupport(List<Object[]> listed, SupportSource car, GuidedSession.Clock clock, long budgetMs, int ceiling) {
        long deadline = clock.now() + budgetMs;
        SupportRun run = new SupportRun();
        Set<String> done = new TreeSet<>();
        for (Object[] l : listed) {
            String name = (String) l[0];
            int id = (Integer) l[1];
            boolean sensor = (Boolean) l[2];
            String key = (sensor ? "s" : "f") + id;
            if (done.contains(key)) {
                continue;   // same ID under two names (shared constants)
            }
            if (clock.now() > deadline) {
                run.stoppedBy = "time";
                break;
            }
            if (run.stored >= ceiling) {
                run.stoppedBy = "ceiling";
                break;
            }
            done.add(key);
            run.checked++;
            EcarxReader.Reading support = car.supported(sensor, id);
            String st = support.text();
            run.statusCounts.put(st, (run.statusCounts.get(st) instanceof Integer ? (Integer) run.statusCounts.get(st) : 0) + 1);
            if (!EcarxReader.saysSupported(support)) {
                continue;
            }
            run.supportedCount++;
            String cls = name.substring(0, name.indexOf('.'));
            run.byClass.put(cls, (run.byClass.get(cls) instanceof Integer ? (Integer) run.byClass.get(cls) : 0) + 1);
            Json.Obj values = Json.obj();
            List<VehicleSignals.Signal> queue = new ArrayList<>();
            if (sensor) {
                queue.add(new VehicleSignals.Signal(name, VehicleSignals.Kind.SENSOR_EVENT, id, 0, name));
                queue.add(new VehicleSignals.Signal(name, VehicleSignals.Kind.SENSOR_VALUE, id, 0, name));
            } else {
                int[] zones = car.zones(id);
                if (zones.length > 0) {
                    for (int i = 0; i < zones.length && i < MAX_ZONES; i++) {
                        queue.add(new VehicleSignals.Signal(name, VehicleSignals.Kind.FUNCTION_ZONE, id, zones[i], name));
                    }
                } else {
                    queue.add(new VehicleSignals.Signal(name, VehicleSignals.Kind.FUNCTION, id, 0, name));
                }
            }
            for (int i = 0; i < queue.size(); i++) {
                if (run.stored >= ceiling) {
                    run.stoppedBy = "ceiling";   // this ID's remaining values are not read
                    break;
                }
                VehicleSignals.Signal s = queue.get(i);
                EcarxReader.Reading r = car.read(s);
                values.put(s.endpoint(), r.text());
                run.stored++;
                if (r.ok()) {
                    run.found.add(s);
                }
                if (s.kind == VehicleSignals.Kind.FUNCTION && needsFloat(r)) {
                    queue.add(new VehicleSignals.Signal(name, VehicleSignals.Kind.CUSTOMIZE, id, EcarxReader.ZONE_GLOBAL, name));
                }
            }
            run.rows.add(Json.obj().put("name", name).put("id", VehicleSignals.hex(id)).put("support", st).put("values", values));
            if (run.stoppedBy != null) {
                break;
            }
        }
        return run;
    }

    /** The values Explore watches: the support check's readable list, at most {@link #MAX_EXPLORE_WATCHES}. */
    static List<VehicleSignals.Signal> exploreSignals(List<VehicleSignals.Signal> all) {
        return all.size() > MAX_EXPLORE_WATCHES ? all.subList(0, MAX_EXPLORE_WATCHES) : all;
    }

    /** Watches for the Explore step: the values the support check could read, up to 3000. Empty until it has run. */
    static List<GuidedSession.Watch> exploreWatches(final EcarxReader reader) {
        List<GuidedSession.Watch> out = new ArrayList<>();
        for (final VehicleSignals.Signal s : exploreSignals(readable)) {
            out.add(new GuidedSession.Watch(s.endpoint(), new GuidedSession.Source() {
                @Override
                public EcarxReader.Reading read() {
                    return s.read(reader);
                }
            }));
        }
        return out;
    }

    /** Reading names for speed signs, speed limits and navigation: the drive step watches these first. */
    static final Pattern SIGN_NAME = Pattern.compile(
            "TRAFFIC_SIGN|TSI|TSR|SPEED_LIMIT|ROAD_SIGH|ROAD_SPEED|NAVI_MAP|HZN|ELECTRONIC_EYE|INTERVAL_CAMERA");
    /** Navigation and HUD names, watched first with the sign names (S143). */
    static final Pattern NAV_HUD_NAME = Pattern.compile("NAVI|GUIDANCE|HUD");

    static boolean isSignName(String key) {
        return SIGN_NAME.matcher(key.toUpperCase(Locale.US)).find();
    }

    static boolean isHudClass(String key) {
        return key.toUpperCase(Locale.US).startsWith("IHUD.");
    }

    /** First-watched group: sign names, INavigation and IHUD values, and NAVI, GUIDANCE or HUD names. */
    static boolean isFirstWatched(String key) {
        return isSignName(key) || key.startsWith("INavigation.") || isHudClass(key)
                || NAV_HUD_NAME.matcher(key.toUpperCase(Locale.US)).find();
    }

    /** Every readable IHUD value, as watches to read once (HUD settings snapshot). Never writes. */
    static List<GuidedSession.Watch> hudSnapshot(final EcarxReader reader, List<VehicleSignals.Signal> readableList) {
        List<GuidedSession.Watch> out = new ArrayList<>();
        for (final VehicleSignals.Signal s : readableList) {
            if (isHudClass(s.key)) {
                out.add(new GuidedSession.Watch(s.endpoint(), new GuidedSession.Source() {
                    @Override
                    public EcarxReader.Reading read() {
                        return s.read(reader);
                    }
                }));
            }
        }
        return out;
    }

    /**
     * The values the drive step watches besides the fixed signals: every value of the support check's readable list, the
     * sign/limit/navigation/HUD values first (S175: no cut here; Explore keeps its own). {@code exclude} holds endpoints
     * already watched.
     */
    static List<VehicleSignals.Signal> driveSignals(List<VehicleSignals.Signal> all, Set<String> exclude) {
        List<VehicleSignals.Signal> out = new ArrayList<>();
        List<VehicleSignals.Signal> rest = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>(exclude);
        for (VehicleSignals.Signal s : all) {
            if (!seen.add(s.endpoint())) {
                continue;
            }
            (isFirstWatched(s.key) ? out : rest).add(s);
        }
        out.addAll(rest);
        return out;
    }

    /**
     * The drive step's watches: the fixed signals ({@code fixed}, first values logged) then the wide set (changes
     * only). Every first-watched value gets the sign group's line cap and reserve. Private names never get here: the
     * readable list is built from the non-private names, and one that got in anyway is left out.
     */
    static List<GuidedSession.Watch> driveWatches(final EcarxReader reader, List<GuidedSession.Watch> fixed,
            List<VehicleSignals.Signal> readableList) {
        List<GuidedSession.Watch> out = new ArrayList<>(fixed);
        Set<String> exclude = new java.util.HashSet<>();
        for (GuidedSession.Watch w : fixed) {
            // Raw speed changes every poll: only its 5 km/h steps are watched
            exclude.add(w.endpoint.endsWith(GuidedSession.SPEED_STEPS)
                    ? w.endpoint.substring(0, w.endpoint.length() - GuidedSession.SPEED_STEPS.length()) : w.endpoint);
        }
        for (final VehicleSignals.Signal s : driveSignals(readableList, exclude)) {
            if (isPrivateConstant(s.key.substring(s.key.indexOf('.') + 1))) {
                continue;
            }
            out.add(new GuidedSession.Watch(s.endpoint(), new GuidedSession.Source() {
                @Override
                public EcarxReader.Reading read() {
                    return s.read(reader);
                }
            }, true, isFirstWatched(s.key)));
        }
        return out;
    }

    /* ------------------------------------------------------------------ unnamed IDs */

    /** Support queries on IDs next to the named ones. Needs the catalogue first. Never reads a value. */
    static Result unnamedIds(EcarxReader reader, Context context) {
        if (!reader.connected()) {
            reader.connect(context);
        }
        Json.Obj summary = Json.obj().put("status", reader.status());
        UnnamedScan.Named n = named;
        if (!reader.connected() || n.isEmpty()) {
            summary.put("error", n.isEmpty() ? "run the catalogue first" : "vehicle interface not connected");
            return new Result("error", summary, null);
        }
        final EcarxReader car = reader;
        GuidedSession.Clock clock = new GuidedSession.Clock() {
            @Override
            public long now() {
                return SystemClock.elapsedRealtime();
            }
        };
        long start = clock.now();
        UnnamedScan.Run run = UnnamedScan.scan(n, new UnnamedScan.Asker() {
            @Override
            public EcarxReader.Reading functionSupported(int id) {
                return car.functionSupported(id);
            }

            @Override
            public EcarxReader.Reading sensorSupported(int id) {
                return car.sensorSupported(id);
            }
        }, clock, UnnamedScan.BUDGET_MS, UnnamedScan.MAX_QUERIES);
        return unnamedResult(summary, run, clock.now() - start);
    }

    static Result unnamedResult(Json.Obj summary, UnnamedScan.Run run, long elapsedMs) {
        summary.put("queried", run.queried).put("groups", run.groups).put("supported", run.supportedCount)
                .put("controlsAsked", run.controlsAsked).put("controlsSupported", run.controlsSupported)
                .put("unreliable", run.unreliable()).put("elapsedMs", elapsedMs).put("detailTruncated", run.detailTruncated)
                .put("stoppedEarly", run.stoppedBy != null);
        if (run.stoppedBy != null) {
            summary.put("stoppedBy", run.stoppedBy);
        }
        return new Result("ok", summary, Json.obj().put("unnamed", run.rows));
    }

    /* ------------------------------------------------------------------ Android car properties */

    static Result carProperties(Context context) {
        return carPropertiesResult(CarPropertiesReader.collect(context.getApplicationContext()));
    }

    static Result carPropertiesResult(CarPropertiesReader.Scan s) {
        Json.Obj summary = Json.obj().put("status", s.status).put("error", s.error).put("reason", s.reason)
                .put("propertyCount", s.propertyCount).put("named", s.named).put("read", s.read).put("denied", s.denied)
                .put("failed", s.failed).put("skippedPrivate", s.skippedPrivate).put("skippedUnnamed", s.skippedUnnamed)
                .put("truncated", s.truncated).put("stoppedBy", s.stoppedBy);
        if (s.settingZeekr != null) {
            summary.put("zeekrBsm", s.settingZeekr);
        }
        return new Result(s.status, summary, Json.obj().put("properties", s.rows));
    }

    /* ------------------------------------------------------------------ app and service inventory */

    static final int MAX_PACKAGES = 400;
    static final int MAX_PACKAGE_BYTES = 120 * 1024;
    static final long PACKAGES_BUDGET_MS = 15_000;
    /** Components listed per kind and package; the rest is only counted. */
    static final int MAX_COMPONENTS = 60;
    /** Packages whose names say they belong to the car or its maps: listed first, named in the summary. */
    static final Pattern CAR_PACKAGE = Pattern.compile("(?i)(ecarx|zeekr|geely|navi|amap|autonavi|\\.maps?(\\.|$)|lynk)");

    /** What the inventory asks of the package manager, so its caps run against a fake. */
    interface PackageSource {
        List<String> names();

        boolean system(String name);

        /** Version and components of one package; may throw (one bad package never stops the rest). */
        Json.Obj details(String name) throws Exception;
    }

    /**
     * System apps only, with their components: nothing is started, bound or queried. User-installed apps are only
     * counted (privacy). At most {@code maxPackages} packages and {@code maxBytes} characters of detail.
     */
    static Result inventory(PackageSource src, GuidedSession.Clock clock, long budgetMs, int maxPackages, int maxBytes) {
        long deadline = clock.now() + budgetMs;
        List<String> system = new ArrayList<>();
        int user = 0;
        for (String name : new TreeSet<>(src.names())) {
            if (src.system(name)) {
                system.add(name);
            } else {
                user++;
            }
        }
        // The car's own packages first, so a cap keeps them
        List<String> ordered = new ArrayList<>();
        List<String> carPackages = new ArrayList<>();
        for (String name : system) {
            (CAR_PACKAGE.matcher(name).find() ? carPackages : ordered).add(name);
        }
        carPackages.addAll(ordered);
        Json.Arr list = Json.arr();
        Json.Arr car = Json.arr();
        int bytes = 0;
        int failed = 0;
        String truncatedBy = null;
        for (String name : carPackages) {
            if (CAR_PACKAGE.matcher(name).find() && car.size() < 100) {
                car.add(name);
            }
            if (truncatedBy != null) {
                continue;
            }
            if (list.size() >= maxPackages) {
                truncatedBy = "count";
                continue;
            }
            if (clock.now() > deadline) {
                truncatedBy = "time";
                continue;
            }
            Json.Obj d;
            try {
                d = src.details(name);
            } catch (Throwable t) {
                failed++;
                continue;
            }
            if (d == null) {
                failed++;
                continue;
            }
            int size = d.toString().length();
            if (bytes + size > maxBytes) {
                truncatedBy = "size";
                continue;
            }
            bytes += size;
            list.add(d);
        }
        Json.Obj summary = Json.obj().put("systemCount", system.size()).put("userInstalledCount", user)
                .put("listed", list.size()).put("failed", failed).put("truncated", truncatedBy != null)
                .put("truncatedBy", truncatedBy).put("detailChars", bytes).put("carPackages", car);
        return new Result("ok", summary, Json.obj().put("packages", list));
    }

    static Result packageInventory(final Context context) {
        final PackageManager pm = context.getPackageManager();
        final java.util.Map<String, Boolean> systemApp = new java.util.HashMap<>();
        PackageSource src = new PackageSource() {
            @Override
            public List<String> names() {
                for (PackageInfo p : pm.getInstalledPackages(0)) {
                    systemApp.put(p.packageName, isSystem(p.applicationInfo));
                }
                return new ArrayList<>(systemApp.keySet());
            }

            @Override
            public boolean system(String name) {
                return Boolean.TRUE.equals(systemApp.get(name));
            }

            @Override
            public Json.Obj details(String name) throws Exception {
                int flags = PackageManager.GET_SERVICES | PackageManager.GET_PROVIDERS | PackageManager.GET_RECEIVERS
                        | PackageManager.GET_ACTIVITIES;
                PackageInfo p = pm.getPackageInfo(name, flags);
                Json.Obj o = Json.obj().put("name", name).put("version", p.versionName);
                Json.Arr services = Json.arr();
                if (p.services != null) {
                    for (android.content.pm.ServiceInfo s : p.services) {
                        services.add(component(name, s.name, s.exported, s.permission));
                    }
                }
                Json.Arr providers = Json.arr();
                if (p.providers != null) {
                    for (android.content.pm.ProviderInfo s : p.providers) {
                        providers.add(component(name, s.name, s.exported, s.readPermission)
                                + (s.writePermission == null ? "" : " write=" + s.writePermission)
                                + (s.authority == null ? "" : " authority=" + s.authority));
                    }
                }
                Json.Arr receivers = Json.arr();
                if (p.receivers != null) {
                    for (android.content.pm.ActivityInfo s : p.receivers) {
                        receivers.add(component(name, s.name, s.exported, s.permission));
                    }
                }
                Json.Arr activities = Json.arr();
                if (p.activities != null) {
                    for (android.content.pm.ActivityInfo s : p.activities) {
                        activities.add(component(name, s.name, s.exported, s.permission));
                    }
                }
                return o.put("services", capped(services)).put("providers", capped(providers))
                        .put("receivers", capped(receivers)).put("activities", capped(activities));
            }
        };
        GuidedSession.Clock clock = new GuidedSession.Clock() {
            @Override
            public long now() {
                return SystemClock.elapsedRealtime();
            }
        };
        return inventory(src, clock, PACKAGES_BUDGET_MS, MAX_PACKAGES, MAX_PACKAGE_BYTES);
    }

    /** {@code .Name} (package prefix dropped), then {@code exported} and the permission it asks for, if any. */
    static String component(String pkg, String cls, boolean exported, String permission) {
        String shortName = cls != null && cls.startsWith(pkg + ".") ? cls.substring(pkg.length()) : cls;
        return shortName + (exported ? " exported" : "") + (permission == null ? "" : " perm=" + permission);
    }

    /** At most {@link #MAX_COMPONENTS} entries; the rest is counted in a last entry. */
    static Json.Arr capped(Json.Arr all) {
        if (all.size() <= MAX_COMPONENTS) {
            return all;
        }
        Json.Arr out = Json.arr();
        for (int i = 0; i < MAX_COMPONENTS; i++) {
            out.add(all.list.get(i));
        }
        return out.add("… " + (all.size() - MAX_COMPONENTS) + " more");
    }

    /** Charging-domain function IDs (0x24xxxxxx, as the known charging signals are). */
    static boolean isChargeDomain(int id) {
        return (id >>> 24) == 0x24;
    }

    @SuppressWarnings("deprecation")
    static List<String> dexClassNames(String jarPath) {
        List<String> out = new ArrayList<>();
        try {
            dalvik.system.DexFile dex = new dalvik.system.DexFile(jarPath);
            try {
                Enumeration<String> e = dex.entries();
                while (e.hasMoreElements()) {
                    out.add(e.nextElement());
                }
            } finally {
                dex.close();
            }
        } catch (Throwable t) {
            out.add("!" + EcarxReader.describe(t));
        }
        return out;
    }

    private static int countAll(Json.Obj methods) {
        int n = 0;
        for (Object v : methods.map.values()) {
            if (v instanceof Json.Arr) {
                n += ((Json.Arr) v).size();
            }
        }
        return n;
    }

    /* ------------------------------------------------------------------ helpers */

    /** {@code getprop <key>}: read-only, one key per call. */
    static String getprop(String key) {
        return Getprop.read(key);
    }

    static boolean classExists(String name) {
        return ReflectGate.exists(name);
    }

    static boolean granted(Context context, String permission) {
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private static Json.Arr sizes(Size[] sizes) {
        Json.Arr a = Json.arr();
        if (sizes != null) {
            for (Size s : sizes) {
                a.add(s.getWidth() + "x" + s.getHeight());
            }
        }
        return a;
    }

    private static Json.Arr intArr(int[] values) {
        Json.Arr a = Json.arr();
        if (values != null) {
            for (int v : values) {
                a.add(v);
            }
        }
        return a;
    }

    static String facingName(Integer facing) {
        if (facing == null) {
            return null;
        }
        switch (facing) {
            case CameraCharacteristics.LENS_FACING_FRONT:
                return "front";
            case CameraCharacteristics.LENS_FACING_BACK:
                return "back";
            case CameraCharacteristics.LENS_FACING_EXTERNAL:
                return "external";
            default:
                return String.valueOf(facing);
        }
    }

    static String formatName(int format) {
        switch (format) {
            case ImageFormat.JPEG:
                return "JPEG";
            case ImageFormat.YUV_420_888:
                return "YUV_420_888";
            case ImageFormat.PRIVATE:
                return "PRIVATE";
            case ImageFormat.RAW_SENSOR:
                return "RAW_SENSOR";
            case ImageFormat.RAW10:
                return "RAW10";
            case ImageFormat.NV21:
                return "NV21";
            case ImageFormat.YV12:
                return "YV12";
            case ImageFormat.DEPTH16:
                return "DEPTH16";
            default:
                return "format_" + format;
        }
    }
}
