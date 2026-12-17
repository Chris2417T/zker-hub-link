package com.zkerhub.link.app;

import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;

/**
 * GPS only (DECISIONS S46): the speed and position of the head unit's own receiver, one fix a second, delivered on the
 * main thread. Asks for no permission itself: without the location permission it reports "unavailable" and stays quiet.
 * It never touches the car.
 */
final class GpsInputs implements CarInputs {
    private final Context context;
    private LocationManager manager;
    private LocationListener listener;

    GpsInputs(Context context) {
        this.context = context;
    }

    static boolean permitted(Context context) {
        return context.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void start(final Sink sink) {
        if (listener != null) {
            return;
        }
        if (!permitted(context)) {
            sink.onUnavailable();
            return;
        }
        manager = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        listener = new LocationListener() {
            @Override
            public void onLocationChanged(Location l) {
                double speed = l.hasSpeed() ? l.getSpeed() : Double.NaN;
                boolean bearingOk = l.hasBearing() && (!l.hasBearingAccuracy() || l.getBearingAccuracyDegrees() <= Theme.GPS_MAX_BEARING_ERROR_DEG);
                Fix fix = new Fix(l.getLatitude(), l.getLongitude(), l.hasAccuracy() ? l.getAccuracy() : Double.NaN, speed,
                        bearingOk ? l.getBearing() : Double.NaN);
                ApproxLocation.remember(context, fix);
                sink.onFix(fix);
            }

            @Override
            public void onStatusChanged(String provider, int status, Bundle extras) {
            }

            @Override
            public void onProviderEnabled(String provider) {
            }

            @Override
            public void onProviderDisabled(String provider) {
                sink.onUnavailable();
            }
        };
        try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, Theme.GPS_INTERVAL_MS, 0, listener, Looper.getMainLooper());
        } catch (SecurityException | IllegalArgumentException e) {
            listener = null;
            sink.onUnavailable();
        }
    }

    @Override
    public void stop() {
        if (listener != null) {
            try {
                manager.removeUpdates(listener);
            } catch (SecurityException e) {
                // permission withdrawn: nothing is listening any more
            }
            listener = null;
        }
    }
}
