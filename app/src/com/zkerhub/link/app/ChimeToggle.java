package com.zkerhub.link.app;

/**
 * The rail's chime button (DECISIONS S84): a tap flips the stored chime switch, and the label shows its state. The drive
 * notification's action flips the same switch and says what a tap does (S173, S185).
 */
final class ChimeToggle {
    private ChimeToggle() {
    }

    static boolean next(boolean on) {
        return !on;
    }

    static String label(boolean on) {
        return on ? "Chime on" : "Chime off";
    }

    /** The notification action: the opposite of the state, so "Mute chime" while the chime is on. */
    static String actionLabel(boolean on) {
        return on ? "Mute chime" : "Unmute chime";
    }
}
