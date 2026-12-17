package com.zkerhub.link.app;

/**
 * Whether one of Zker Hub Link's own screens (home, Settings with Guided setup, the map) is in front (DECISIONS SS6). The floating power bar and the
 * rail's sign step aside while it is, because they cover the screen's controls, and come back the moment another app is in front. Each screen calls
 * {@link #started} from onStart and {@link #stopped} from onStop: a screen opening another of ours starts that one before the first stops, so the count
 * never touches 0 on the way between them, and only leaving for another app does. The one listener (the drive) is told on the change, not asked on a timer.
 */
final class OwnScreen {
    private static int started;
    private static Runnable listener;

    private OwnScreen() {
    }

    /** One of our screens became visible. */
    static synchronized void started() {
        started++;
        if (started == 1) {
            SprintSession sprint = SprintSession.active();
            if (sprint != null) {
                sprint.ownScreenFront();
            }
            tell();
        }
    }

    /** One of our screens is no longer visible; a call without its start changes nothing. */
    static synchronized void stopped() {
        if (started == 0) {
            return;
        }
        started--;
        if (started == 0) {
            tell();
        }
    }

    /** How many of our screens are in front now (a screen opening another starts that one first, so it is 2 for a moment). */
    static synchronized int count() {
        return started;
    }

    /** True while at least one of our screens is in front. */
    static synchronized boolean inFront() {
        return started > 0;
    }

    /** True when our own screen in front makes the sign, rail and power bar step aside: one of ours is in front and "Show over Zker Hub Link screens" is off (SS14). */
    static synchronized boolean steps(boolean showOver) {
        return started > 0 && !showOver;
    }

    /** The drive's listener, or null for none: it runs on every change of {@link #inFront}. */
    static synchronized void listen(Runnable next) {
        listener = next;
    }

    private static void tell() {
        if (listener != null) {
            listener.run();
        }
    }

    /** For a test: the state of a fresh process. */
    static synchronized void reset() {
        started = 0;
        listener = null;
    }
}
