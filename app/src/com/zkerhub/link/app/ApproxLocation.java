package com.zkerhub.link.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;

/**
 * Approximate car location fallback for the Map Editor when underground or in a parking garage without live GPS.
 * Remembers the last GPS fix obtained by the car in memory on every fix and persists it to its own small preferences
 * file ({@link #FILE}, never the main settings file, F2) only when at least {@link Theme#LAST_LOC_SAVE_MS} have passed
 * and the car has moved at least {@link Theme#LAST_LOC_MIN_M}, plus once on drive teardown ({@link #flush}).
 * Never used for driving speed-limit matching (which stays strictly GPS-only in {@link GpsInputs}).
 */
final class ApproxLocation {
    /** Dedicated preferences file for last known location so saving never rewrites main settings or wakes their listeners. */
    static final String FILE = "last_loc";
    static final String KEY = AppPrefs.LAST_LOC;

    interface Listener {
        void onApprox(CarInputs.Fix fix);
    }

    /** Pure-Java state & throttle logic for last-location persistence (unit-testable on the JVM). */
    static final class Tracker {
        private volatile CarInputs.Fix latest;
        private CarInputs.Fix stored;
        private boolean loaded;
        private boolean hasSaved;
        private long savedAt;

        synchronized void remember(SharedPreferences locPrefs, SharedPreferences legacyPrefs, CarInputs.Fix fix, long nowMs) {
            if (fix == null || Double.isNaN(fix.lat) || Double.isNaN(fix.lon)) {
                return;
            }
            latest = fix;
            if (locPrefs == null) {
                return;
            }
            loadIfNeeded(locPrefs, legacyPrefs);
            boolean timeOk = !hasSaved || nowMs - savedAt >= Theme.LAST_LOC_SAVE_MS;
            boolean moved = stored == null || distanceM(stored.lat, stored.lon, fix.lat, fix.lon) >= Theme.LAST_LOC_MIN_M;
            if (timeOk && moved) {
                save(locPrefs, fix);
                stored = fix;
                hasSaved = true;
                savedAt = nowMs;
            }
        }

        /** Persists the latest in-memory fix once when a drive ends if it moved at least {@link Theme#LAST_LOC_MIN_M} from stored. */
        synchronized void flush(SharedPreferences locPrefs, SharedPreferences legacyPrefs, long nowMs) {
            CarInputs.Fix fix = latest;
            if (fix == null || locPrefs == null) {
                return;
            }
            loadIfNeeded(locPrefs, legacyPrefs);
            if (stored == null || distanceM(stored.lat, stored.lon, fix.lat, fix.lon) >= Theme.LAST_LOC_MIN_M) {
                save(locPrefs, fix);
                stored = fix;
                hasSaved = true;
                savedAt = nowMs;
            }
        }

        synchronized CarInputs.Fix cached(SharedPreferences locPrefs, SharedPreferences legacyPrefs) {
            CarInputs.Fix mem = latest;
            if (mem != null) {
                return mem;
            }
            if (locPrefs == null) {
                return null;
            }
            loadIfNeeded(locPrefs, legacyPrefs);
            return stored;
        }

        private void loadIfNeeded(SharedPreferences locPrefs, SharedPreferences legacyPrefs) {
            if (loaded) {
                return;
            }
            loaded = true;
            stored = parse(locPrefs.getString(KEY, ""));
            if (legacyPrefs != null) {
                String old = legacyPrefs.getString(KEY, null);
                if (old != null) {
                    if (stored == null) {
                        CarInputs.Fix migrated = parse(old);
                        if (migrated != null) {
                            stored = migrated;
                            save(locPrefs, migrated);
                        }
                    }
                    legacyPrefs.edit().remove(KEY).apply();
                }
            }
        }
    }

    private static final Tracker SHARED = new Tracker();

    private final Context context;
    private LocationManager manager;
    private LocationListener listener;

    ApproxLocation(Context context) {
        this.context = context;
    }

    static boolean permitted(Context context) {
        return context.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == PackageManager.PERMISSION_GRANTED
                || context.checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION") == PackageManager.PERMISSION_GRANTED;
    }

    /** Haversine distance in metres between two WGS84 coordinates. */
    static double distanceM(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2.0) * Math.sin(dLat / 2.0)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2.0) * Math.sin(dLon / 2.0);
        return Theme.EARTH_RADIUS_M * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0.0, 1.0 - a)));
    }

    static void save(SharedPreferences locPrefs, CarInputs.Fix fix) {
        if (locPrefs == null || fix == null || Double.isNaN(fix.lat) || Double.isNaN(fix.lon)) {
            return;
        }
        long acc = Double.isNaN(fix.accuracyM) || fix.accuracyM <= 0 ? 0 : Math.round(fix.accuracyM);
        locPrefs.edit().putString(KEY, fix.lat + "," + fix.lon + "," + acc).apply();
    }

    static CarInputs.Fix parse(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        String[] parts = raw.split(",");
        if (parts.length < 2) {
            return null;
        }
        try {
            double lat = Double.parseDouble(parts[0]);
            double lon = Double.parseDouble(parts[1]);
            double acc = parts.length >= 3 ? Double.parseDouble(parts[2]) : 0;
            if (Double.isNaN(lat) || Double.isNaN(lon)) {
                return null;
            }
            return new CarInputs.Fix(lat, lon, acc > 0 ? acc : Double.NaN, Double.NaN, Double.NaN);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static SharedPreferences locPrefs(Context context) {
        return context == null ? null : context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    private static SharedPreferences legacyPrefs(Context context) {
        return context == null ? null : context.getSharedPreferences(AppPrefs.FILE, Context.MODE_PRIVATE);
    }

    /** Records a fix obtained by the car in memory and persists it (throttled by time and movement) to {@link #FILE}. */
    static void remember(Context context, CarInputs.Fix fix) {
        long now = context == null ? 0 : SystemClock.elapsedRealtime();
        SHARED.remember(locPrefs(context), legacyPrefs(context), fix, now);
    }

    /** Saves the latest fix once when the drive ends if it moved at least {@link Theme#LAST_LOC_MIN_M} from the stored position. */
    static void flush(Context context) {
        long now = context == null ? 0 : SystemClock.elapsedRealtime();
        SHARED.flush(locPrefs(context), legacyPrefs(context), now);
    }

    /** Returns the most recent cached car location (in-memory or persisted in {@link #FILE}), or null when none exists. */
    static CarInputs.Fix cached(Context context) {
        return SHARED.cached(locPrefs(context), legacyPrefs(context));
    }

    /** Listens for approximate network/passive fixes from the head unit while the Map Editor is open. */
    void start(final Listener out) {
        if (listener != null || !permitted(context)) {
            return;
        }
        manager = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        if (manager == null) {
            return;
        }
        listener = new LocationListener() {
            @Override
            public void onLocationChanged(Location l) {
                if (l == null) {
                    return;
                }
                CarInputs.Fix f = new CarInputs.Fix(l.getLatitude(), l.getLongitude(),
                        l.hasAccuracy() ? l.getAccuracy() : Double.NaN, Double.NaN, Double.NaN);
                remember(context, f);
                out.onApprox(f);
            }

            @Override
            public void onStatusChanged(String provider, int status, Bundle extras) {
            }

            @Override
            public void onProviderEnabled(String provider) {
            }

            @Override
            public void onProviderDisabled(String provider) {
            }
        };
        listenProvider(LocationManager.NETWORK_PROVIDER);
        listenProvider(LocationManager.PASSIVE_PROVIDER);
    }

    private void listenProvider(String provider) {
        try {
            manager.requestLocationUpdates(provider, Theme.GPS_INTERVAL_MS, 0, listener, Looper.getMainLooper());
        } catch (SecurityException | IllegalArgumentException e) {
            // Provider unavailable on this head unit; other provider or cached last fix still works
        }
    }

    void stop() {
        if (listener != null) {
            try {
                manager.removeUpdates(listener);
            } catch (SecurityException e) {
                // Permission withdrawn
            }
            listener = null;
        }
    }
}
