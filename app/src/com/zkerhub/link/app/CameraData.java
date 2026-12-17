package com.zkerhub.link.app;

import android.content.Context;
import java.io.IOException;
import java.io.InputStream;

/**
 * Loads the offline speed-camera dataset (Singapore and Peninsular Malaysia) ({@code res/raw/sg_cameras.bin}) once and remembers any load error
 * so the Cameras settings page and homepage card can show the live dataset count or error cleanly (A6 P1/P4).
 */
final class CameraData {
    private static CameraFile cached;
    private static String error;
    private static boolean loaded;

    private CameraData() {
    }

    /** Loads and caches {@code sg_cameras.bin}; returns null when missing or damaged and records the reason in {@link #error()}. */
    static synchronized CameraFile load(Context context) {
        if (loaded) {
            return cached;
        }
        loaded = true;
        int id = context.getResources().getIdentifier("sg_cameras", "raw", context.getPackageName());
        if (id == 0) {
            error = "Camera file is missing";
            return null;
        }
        InputStream in = null;
        try {
            in = context.getResources().openRawResource(id);
            cached = CameraFile.load(in);
            error = null;
        } catch (IOException | RuntimeException e) {
            cached = null;
            error = e.getMessage() == null ? "Camera file error" : e.getMessage();
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                    // nothing left to do
                }
            }
        }
        return cached;
    }

    static synchronized String error() {
        return error;
    }

    /** Formats a {@code yyyymmdd} integer date as {@code yyyy-mm-dd}, or empty string when 0. */
    static String formatDate(int yyyymmdd) {
        if (yyyymmdd <= 0) {
            return "";
        }
        String s = String.valueOf(yyyymmdd);
        return s.length() == 8 ? s.substring(0, 4) + "-" + s.substring(4, 6) + "-" + s.substring(6, 8) : s;
    }

    /** Short status line for the Cameras page and homepage card. */
    static String statusLine(Context context, int userCount, int mutedCount) {
        CameraFile file = load(context);
        if (file == null) {
            return error == null ? "Camera file unavailable" : error;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(file.count()).append(" cameras");
        String date = formatDate(file.buildDate());
        if (!date.isEmpty()) {
            sb.append(" (").append(date).append(")");
        }
        if (userCount > 0) {
            sb.append(" · ").append(userCount).append(" mine");
        }
        if (mutedCount > 0) {
            sb.append(" · ").append(mutedCount).append(" muted");
        }
        return sb.toString();
    }

    /** Formats a micro-degree coordinate pair cleanly for the My cameras and Muted cameras lists. */
    static String formatCoords(int latE6, int lonE6) {
        return formatE6(latE6) + ", " + formatE6(lonE6);
    }

    private static String formatE6(int v) {
        boolean neg = v < 0;
        long abs = Math.abs((long) v);
        long whole = abs / Theme.PERCENT / Theme.PERCENT / Theme.PERCENT;
        long frac = (abs / Theme.PERCENT) % (Theme.PERCENT * Theme.PERCENT);
        String f = String.valueOf(frac);
        while (f.length() < 4) {
            f = "0" + f;
        }
        return (neg ? "-" : "") + whole + "." + f;
    }

    /** Human-readable description of any muted camera ID (resolved against My cameras or sg_cameras.bin). */
    static String describeCamera(Context context, long id, java.util.List<CameraStore.UserCamera> users) {
        if (users != null) {
            for (CameraStore.UserCamera u : users) {
                if (u.id == id) {
                    String dir = u.bearing == CameraFile.BEARING_UNKNOWN ? "Both ways" : u.bearing + "°";
                    return "My camera · " + formatCoords(u.latE6, u.lonE6) + " · " + dir;
                }
            }
        }
        CameraFile file = load(context);
        if (file != null) {
            for (int i = 0; i < file.count(); i++) {
                if (file.id(i) == id) {
                    String kind = file.redLight(i) ? "Red-light"
                            : file.type(i) == CameraFile.TYPE_MOBILE ? "Mobile" : "Fixed";
                    String dir = file.bearing(i) == CameraFile.BEARING_UNKNOWN ? "Both ways" : file.bearing(i) + "°";
                    return kind + " · " + formatCoords(file.latE6(i), file.lonE6(i)) + " · " + dir;
                }
            }
        }
        return "Camera #" + id;
    }

    /** Per-source dates and staleness note (S126b item 7: warns honestly when the speed list is over 12 months older than buildDate). */
    static String sourcesLine(Context context) {
        CameraFile file = load(context);
        if (file == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Speed list ").append(orUnknown(file.speedListDate()));
        sb.append(" · Mobile ").append(orUnknown(file.mobileListDate()));
        sb.append(" · OSM ").append(orUnknown(file.osmDate()));
        if (isStale(file.speedListDate(), file.buildDate())) {
            sb.append(" · Data may be out of date (> 12 months old)");
        }
        return sb.toString();
    }

    /** True when {@code sourceDate} (yyyymmdd) is more than 12 months older than {@code refDate} (yyyymmdd). */
    static boolean isStale(int sourceDate, int refDate) {
        if (sourceDate <= 0 || refDate <= 0) {
            return false;
        }
        int sy = sourceDate / Theme.PERCENT / Theme.PERCENT;
        int sm = (sourceDate / Theme.PERCENT) % Theme.PERCENT;
        int sd = sourceDate % Theme.PERCENT;
        int ry = refDate / Theme.PERCENT / Theme.PERCENT;
        int rm = (refDate / Theme.PERCENT) % Theme.PERCENT;
        int rd = refDate % Theme.PERCENT;
        int months = (ry - sy) * Theme.CAM_MONTHS_PER_YEAR + (rm - sm);
        return months > Theme.CAM_MONTHS_PER_YEAR || (months == Theme.CAM_MONTHS_PER_YEAR && rd > sd);
    }

    private static String orUnknown(int yyyymmdd) {
        String d = formatDate(yyyymmdd);
        return d.isEmpty() ? "—" : d;
    }
}
