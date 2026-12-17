package com.zkerhub.link.app;

/**
 * Whether an app screen starts the drive (DECISIONS S61, S120d, S186a, S186c). Every screen of the app starts it when it shows,
 * while no drive runs, the notification's Stop is not in force and Exit has not been used (the one rule is {@link #startNow}, asked
 * through AppStart). The notification's Stop sets a flag that lives for the process only: it holds until the screen sleeps
 * ({@link #onSleep}) or Exit, and nothing else clears it. Exit sets a latch so the screens it closes start nothing; a launch clears
 * it. A gear P from the car ends nothing (S180). One instance per Speed Limit screen keeps its overlay and location retries (one
 * each per visit) and the guided setup's turn. Pure Java.
 */
final class OpenStart {
    private static volatile boolean stopped;
    private static volatile boolean exited;

    private int attempts;
    private boolean overlayRetried;
    private boolean locationRetried;
    private boolean front;
    private boolean away;

    /** The screen came to the front: one attempt, with the retries fresh. */
    void opened() {
        if (away) {
            // Back from the guided setup: not a new open (S150 P11)
            away = false;
            return;
        }
        attempts = 1;
        overlayRetried = false;
        locationRetried = false;
        front = true;
    }

    /** The screen is about to open the guided setup; its return is not a coming to the front. */
    void leftForWizard() {
        away = true;
    }

    /**
     * True once per coming to the front, when no attempt waits for the overlay or location screen: the guided setup may open then
     * (S135a O3, S150 P10). A return from the setup or Settings is not a coming to the front (S150 P11).
     */
    boolean wizardTurn() {
        if (front && attempts == 0) {
            front = false;
            return true;
        }
        return false;
    }

    /** True at the first resume after a coming to the front, before {@link #shouldStart} uses the attempt: the one-shot check for a charge that began while nothing ran (charge-tracker C6.E, T7). */
    boolean chargeTurn() {
        return front && attempts > 0;
    }

    /** True when this resume starts the drive: every resume counts, not one per visit (S186c). The waiting retry is used up. */
    boolean shouldStart(boolean running) {
        attempts = 0;
        return startNow(stopped, exited, running);
    }

    /** Start now: the user did not stop it (notification Stop or Exit) and no drive runs. The one rule of every screen (S186a). */
    static boolean startNow(boolean stopped, boolean exited, boolean running) {
        return !stopped && !exited && !running;
    }

    /**
     * Whether the screen going off ends the drive (S186b): only when the screen is really off now (a late broadcast after the screen
     * is back on is ignored, S186c) and the developer switch is not keeping the sign. The switch counts only while developer mode is on.
     */
    static boolean endsOnScreenOff(boolean interactive, boolean devMode, boolean keepSwitch) {
        return !interactive && !(devMode && keepSwitch);
    }

    /** A saved state in a process that already showed the screen is a recreate; a new process always counts as a front. */
    static boolean cameToFront(boolean hadSavedState, boolean processShowedScreen) {
        return !(hadSavedState && processShowedScreen);
    }

    /** The attempt is about to open the overlay screen. False when the retry is spent: show the note and stay. */
    boolean overlayStep() {
        if (overlayRetried) {
            return false;
        }
        overlayRetried = true;
        attempts = 1;
        return true;
    }

    /** The attempt is about to ask for location: one more attempt on the return. */
    void locationStep() {
        if (!locationRetried) {
            locationRetried = true;
            attempts = 1;
        }
    }

    /** The chip in the Speed limit card's header (S177, U14): whether the drive runs and the car's gear letter; "—" when the read failed or is unknown. */
    static String statusText(boolean running, Event.Gear gear) {
        String g = gear == Event.Gear.UNKNOWN ? "—" : gear.name();
        return (running ? "Running" : "Stopped") + " · " + g;
    }

    /** The notification's Stop: no start until the screen next sleeps, Exit or a new process. */
    static void markStopped() {
        stopped = true;
    }

    /** The screen is off (S186c): the Stop is over, so the next screen shown starts again. */
    static void onSleep() {
        clearStopped();
        // The sprint ends on every screen off, with the developer keep switch on too (O29)
        SprintSession.sleeping();
    }

    /** Exit (S186c): nothing starts while the screens close. Cleared by {@link #launched} or a new process. */
    static void markExited() {
        exited = true;
    }

    /** The app was opened from outside, not recreated: a start is wanted again after an Exit. */
    static void launched() {
        exited = false;
    }

    static boolean exited() {
        return exited;
    }

    static void clearStopped() {
        stopped = false;
    }

    static boolean stopped() {
        return stopped;
    }
}
