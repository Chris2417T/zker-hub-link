package com.zkerhub.link.app;

/**
 * Whether the floating bar's button strip is up (power-float-controls C1, C1a), without a window or a timer, so a plain JVM test can drive
 * it. A tap on the bar shows it and a second tap hides it; it also hides after Theme POWER_CONTROLS_HIDE_MS with no touch, on a button, when a
 * drag starts, on sleep and on Exit. The hide timer is armed with the strip and cancelled by every way the strip goes, so none is ever left
 * pending after a hide. The strip appears and goes at once: no animation.
 */
final class PowerStripState {
    /** The window and the timer this drives. */
    interface Host {
        void showStrip();

        void hideStrip();

        /** Starts the hide timer (the one Theme timing); a second call restarts it. */
        void arm();

        /** Cancels the hide timer; safe when none is pending. */
        void disarm();
    }

    private final Host host;
    private boolean shown;

    PowerStripState(Host host) {
        this.host = host;
    }

    boolean shown() {
        return shown;
    }

    /** A short tap on the bar: shows the strip, or hides it when it is up. */
    void tapBar() {
        if (shown) {
            hide();
        } else {
            shown = true;
            host.showStrip();
            host.arm();
        }
    }

    /** The timer ran out. */
    void timeout() {
        hide();
    }

    /** A touch on a button, a drag that starts, sleep, Exit and a window that goes away: the strip goes and its timer with it. */
    void hide() {
        host.disarm();
        if (shown) {
            shown = false;
            host.hideStrip();
        }
    }
}
