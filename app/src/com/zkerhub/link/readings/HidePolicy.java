package com.zkerhub.link.readings;

/**
 * What hiding the Car readings screen does to a running step (S158b, S158c, amending S152 W2): with the background watch
 * switch On, hiding the screen during the 10 s countdown starts the BackgroundWatch service at once (same service, same length
 * cap, same off switch and notification), so the step keeps running; a Back or other finishing exit in the countdown ends the
 * step and never starts the service; with the switch Off, or on a step with no watch, the step ends as before. A hidden step
 * whose service is not confirmed running ends at once. Pure Java (unit tested); the screen carries out the answers.
 */
final class HidePolicy {
    /** Where the watch of the running step is: none (no watch step, or not begun), the countdown, asked of the service, on. */
    enum Phase { NONE, COUNTDOWN, ASKED, ON }

    enum Action { STOP_STEP, KEEP, START_SERVICE }

    private HidePolicy() {
    }

    /** The phase from what the screen can see: the watch events say on, the countdown object says asked or counting. */
    static Phase phase(boolean eventsOn, boolean tickAsked, boolean tickCounting) {
        if (eventsOn) {
            return Phase.ON;
        }
        if (tickAsked) {
            return Phase.ASKED;
        }
        return tickCounting ? Phase.COUNTDOWN : Phase.NONE;
    }

    static Action onHide(boolean switchOn, Phase phase, boolean finishing) {
        if (!switchOn) {
            return Action.STOP_STEP;
        }
        switch (phase) {
            case ON:
            case ASKED:
                return Action.KEEP;
            case COUNTDOWN:
                // Closing is not putting it in the background (S158c 2)
                return finishing ? Action.STOP_STEP : Action.START_SERVICE;
            default:
                return Action.STOP_STEP;
        }
    }

    /**
     * Whether a hidden step must end because there is no watch under it (S158c 1): the service failed, stopped while the watch
     * was on, or was not confirmed running within {@code confirmMs} of being asked. A step never polls hidden without the
     * service's notification and off switch.
     */
    static boolean endsHidden(boolean wasOn, boolean serviceRunning, String failure, long sinceAskedMs, long confirmMs) {
        if (failure != null) {
            return true;
        }
        if (serviceRunning) {
            return false;
        }
        return wasOn || sinceAskedMs > confirmMs;
    }
}
