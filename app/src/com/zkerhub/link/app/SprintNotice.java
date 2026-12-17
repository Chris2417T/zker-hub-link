package com.zkerhub.link.app;

import java.util.Map;

/**
 * When the Sprint safety notice must be shown (SP43, SP44, SP45): before a real Arm, until the user accepted the version of its text that is in Theme. Any other stored
 * version asks again, older or newer. A simulated run (developer mode, the car is not moving) never asks. Numbers in, answer out, so it is checked without a screen.
 */
final class SprintNotice {
    private SprintNotice() {
    }

    /** The stored version is the notice's version now. */
    static boolean accepted(Map<String, ?> stored) {
        return SettingsCodec.integer(stored, SettingsCodec.SPRINT_NOTICE, 0) == Theme.SPRINT_NOTICE_VERSION;
    }

    /** Arm must show the notice first. A run is simulated only with developer mode on, the same rule as SprintOverlay.arm (SP48). */
    static boolean needed(Map<String, ?> stored, boolean simulated, boolean dev) {
        return !(simulated && dev) && !accepted(stored);
    }
}
