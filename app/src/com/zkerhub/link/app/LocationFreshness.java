package com.zkerhub.link.app;

import android.os.SystemClock;
import android.view.View;

/**
 * The newest position fix of the corrections map and whether it is still fresh (ui-audit D-D, U6): a fix is kept from its
 * arrival, by the monotonic clock, and shown for {@link Theme#LOCATION_FRESH_MS}; the provider going off clears it at once. The one
 * timer of the screen lives here: it runs while the screen is in front with the Map tab shown, and only looks at the age. It needs no map, so a fix
 * that comes before the map is loaded is kept and shown on load. It asks for no permission and never touches the car.
 */
final class LocationFreshness implements CarInputs.Sink {
    /** The time of the moment, in milliseconds on a clock that never goes back. */
    interface Clock {
        long now();
    }

    /** The shown fix changed: a new one, or none any more. */
    interface Listener {
        void moved();
    }

    private final Clock clock;
    private final Listener listener;
    private final Anim.Every tick;
    private CarInputs.Fix fix;
    private CarInputs.Fix approx;
    private long arrived;

    LocationFreshness(Listener listener) {
        this(new Clock() {
            @Override
            public long now() {
                return SystemClock.elapsedRealtime();
            }
        }, listener);
    }

    LocationFreshness(Clock clock, Listener listener) {
        this.clock = clock;
        this.listener = listener;
        tick = new Anim.Every(Theme.Timing.LOCATION_CHECK, new Runnable() {
            @Override
            public void run() {
                check();
            }
        });
    }

    /** The age check runs from now until {@link #stop}; a fix that went stale while stopped goes at once. */
    void start() {
        check();
        tick.start();
    }

    void stop() {
        tick.stop();
    }

    /** The position is read and its age checked only while the screen is in front and the Map tab is shown (U6b). */
    static boolean wanted(boolean resumed, boolean mapShown) {
        return resumed && mapShown;
    }

    /** The Centre on me button shows for a fresh fix only. */
    static int meVisibility(CarInputs.Fix fresh) {
        return fresh == null ? View.GONE : View.VISIBLE;
    }

    /** The fix to show, or null when there is none or it is too old. */
    CarInputs.Fix fix() {
        return fix;
    }

    /** Approximate/last-known fix kept when no live GPS fix is available (underground/parking garage). */
    CarInputs.Fix approxFix() {
        return approx;
    }

    /** The live fix when fresh, otherwise the approximate/last-known fix, or null when neither exists. */
    CarInputs.Fix displayFix() {
        return fix != null ? fix : approx;
    }

    /** True when only an approximate/last-known fix is available (no live fresh GPS fix). */
    boolean isApprox() {
        return fix == null && approx != null;
    }

    /** Seeds or updates the approximate location without marking it as a live GPS fix. */
    void setApprox(CarInputs.Fix f) {
        if (f == null) {
            return;
        }
        approx = f;
        if (fix == null) {
            listener.moved();
        }
    }

    /** Drops a fix that has reached the freshness time, and says so once. */
    void check() {
        if (fix != null && clock.now() - arrived >= Theme.LOCATION_FRESH_MS) {
            fix = null;
            listener.moved();
        }
    }

    @Override
    public void onFix(CarInputs.Fix f) {
        fix = f;
        approx = f;
        arrived = clock.now();
        listener.moved();
    }

    @Override
    public void onUnavailable() {
        if (fix != null) {
            fix = null;
            listener.moved();
        }
    }

    @Override
    public void onCarSpeed(double kmh) {
    }

    @Override
    public void onGear(Event.Gear gear) {
    }

    @Override
    public void onCarStatus(String why) {
    }
}
