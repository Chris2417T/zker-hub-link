package com.zkerhub.link.app;

/** The rail's HUD button (DECISIONS S74): a tap flips the stored HUD switch, and the label shows its state. */
final class HudToggle {
    private HudToggle() {
    }

    static boolean next(boolean on) {
        return !on;
    }

    static String label(boolean on) {
        return on ? "HUD on" : "HUD off";
    }
}
