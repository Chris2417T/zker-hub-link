package com.zkerhub.link.readings;

import android.app.Application;

/**
 * Hands the application context to {@link CarSensors} when the process starts, so the speed-limit drive service can read
 * the car without passing a context across the class gate (DECISIONS S57). Does nothing else: no read, no thread.
 */
public final class ProbeApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        CarSensors.attach(this);
    }
}
