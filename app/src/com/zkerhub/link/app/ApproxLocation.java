package com.zkerhub.link.app;

import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;

/**
 * Approximate car location fallback for the Map Editor when underground or in a parking garage without live GPS.
 * Remembers the last GPS fix obtained by the car (in memory and persisted in {@link AppPrefs}, throttled) and also
 * listens to the head unit's network and passive providers while the Map Editor is open. Never used for driving
 * speed-limit matching (which stays strictly GPS-only in {@link GpsInputs}).
 */
final class ApproxLocation {
    interface Listener {
        void onApprox(CarInputs.Fix fix);
    }

    private static volatile CarInputs.Fix latest;
    private static volatile long savedAt;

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

    /** Records a fix obtained by the car in memory and persists it to {@link AppPrefs} at most once per {@link Theme#LAST_LOC_SAVE_MS}. */
    static void remember(Context context, CarInputs.Fix fix) {
        if (fix == null || Double.isNaN(fix.lat) || Double.isNaN(fix.lon)) {
            return;
        }
        latest = fix;
        if (context == null) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (savedAt == 0 || now - savedAt >= Theme.LAST_LOC_SAVE_MS) {
            savedAt = now;
            new AppPrefs(context).saveLastLocation(fix.lat, fix.lon, fix.accuracyM);
        }
    }

    /** Returns the most recent cached car location (in-memory or persisted in {@link AppPrefs}), or null when none exists. */
    static CarInputs.Fix cached(Context context) {
        CarInputs.Fix mem = latest;
        if (mem != null) {
            return mem;
        }
        return context == null ? null : new AppPrefs(context).lastLocation();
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
