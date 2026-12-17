package com.zkerhub.link.app;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.os.PowerManager;

/**
 * The one place every app screen asks to start the drive and to end a Stop (DECISIONS S186a, S186c). The rule itself is
 * {@link OpenStart#startNow}; this reads the world for it. Nothing here holds the screen or the car awake.
 */
final class AppStart {
    private AppStart() {
    }

    /**
     * Called from every app screen's onResume. The home screen passes its own per-visit state: it asks for the overlay and location
     * itself, so this only says whether it should go on with its start. Any other screen starts the drive when the overlay is allowed,
     * and never asks for anything (a missing permission starts nothing). A drive that runs is never started again.
     */
    static boolean resumed(ContextWrapper c, OpenStart home) {
        // One-shot check for a charge that began while nothing ran, asked only when the car is plugged (charge-tracker C6.E, C16, T7)
        if (home != null && home.chargeTurn() && !OpenStart.exited() && ChargeReader.plugged(CarFeed.sensors())) {
            ChargeService.start(c, ChargeTracker.OPEN);
        }
        boolean running = DriveService.running();
        if (home != null) {
            return home.shouldStart(running);
        }
        if (OpenStart.startNow(OpenStart.stopped(), OpenStart.exited(), running) && android.provider.Settings.canDrawOverlays(c)) {
            startDrive(c, DriveService.ACTION_START);
        }
        return false;
    }

    /** What a guarded start runs; {@link #tryStart} says whether Android accepted it. */
    interface Starter {
        void start();
    }

    /** Runs a start and returns whether it was accepted. Android may refuse a service start as the app opens (IllegalStateException); any other exception passes through. */
    static boolean tryStart(Starter s) {
        try {
            s.start();
            return true;
        } catch (IllegalStateException e) {
            return false;
        }
    }

    /** The one place the drive service is started from; false when Android refused it. */
    static boolean startDrive(final ContextWrapper c, final String action) {
        return tryStart(new Starter() {
            @Override
            public void start() {
                c.startService(new Intent(c, DriveService.class).setAction(action));
            }
        });
    }

    /**
     * Called from every app screen's onStop: when the screen is off, the notification's Stop is over (S186c). A read of the screen's
     * state only; a sleep that happens while another app is in front is missed, and Exit and reopening still restart.
     */
    static void stopped(Context c) {
        OwnScreen.stopped();
        if (!c.getSystemService(PowerManager.class).isInteractive()) {
            OpenStart.onSleep();
        }
    }

    /** Called from every app screen's onStart (SS6): one of our screens is in front, so the floating power bar and the rail's sign step aside. */
    static void started() {
        OwnScreen.started();
    }
}
