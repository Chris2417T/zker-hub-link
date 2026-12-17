package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * The Layout page's live status line (DECISIONS S167, S167a). Pure Java. Two readings, each only the text of the latest read: the car's
 * Dynamic switch ("1" Dynamic, "0" Standard) and its HUD navigation-information switch ("1" On, "0" Off). Anything else, a failed read
 * or no read yet is "Not read"; each read replaces the one before it, so an old value is never kept past a missing one. The words are
 * Theme's. Listeners are told only when a line changes.
 */
final class HudStatus {
    interface Listener {
        void onStatus();
    }

    private static final HudStatus SHARED = new HudStatus();

    private final List<Listener> listeners = new ArrayList<>();
    private HudMode mode;
    private Boolean nav;

    /** The one object the feed and the Layout page share. */
    static HudStatus shared() {
        return SHARED;
    }

    /** The navigation-information switch from the text of one read, or null when the text is not exactly 1 or 0. */
    static Boolean parseNav(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim();
        if (t.equals("1")) {
            return Boolean.TRUE;
        }
        return t.equals("0") ? Boolean.FALSE : null;
    }

    void listen(Listener l) {
        if (!listeners.contains(l)) {
            listeners.add(l);
        }
    }

    void unlisten(Listener l) {
        listeners.remove(l);
    }

    void onMode(String text) {
        HudMode next = HudModes.parse(text);
        if (next != mode) {
            mode = next;
            tell();
        }
    }

    void onNav(String text) {
        Boolean next = parseNav(text);
        if (next == null ? nav != null : !next.equals(nav)) {
            nav = next;
            tell();
        }
    }

    /** Both readings are forgotten (a fresh start of the feed). */
    void reset() {
        onMode(null);
        onNav(null);
    }

    void resetNav() {
        onNav(null);
    }

    String modeLine() {
        return Theme.HUD_STATUS_MODE_LABEL + (mode == null ? Theme.HUD_STATUS_NOT_READ : mode == HudMode.DYNAMIC ? Theme.HUD_STATUS_DYNAMIC : Theme.HUD_STATUS_STANDARD);
    }

    String navLine() {
        return Theme.HUD_STATUS_NAV_LABEL + (nav == null ? Theme.HUD_STATUS_NOT_READ : nav ? Theme.HUD_STATUS_ON : Theme.HUD_STATUS_OFF);
    }

    /** The whole line. */
    String line() {
        return modeLine() + Theme.HUD_STATUS_JOIN + navLine();
    }

    /** True only for a clean reading of Off: a missing one shows no note. */
    boolean navOff() {
        return nav != null && !nav;
    }

    private void tell() {
        for (Listener l : new ArrayList<>(listeners)) {
            l.onStatus();
        }
    }
}
