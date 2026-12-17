package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * The gear the drive last read, for the Layout canvas's gear box (L1). Pure Java. {@link CarFeed} puts every gear poll's answer here, so the
 * canvas shows the live gear with no poll of its own; with no drive running nothing is put and it stays unknown. Listeners are told only
 * when the gear changes, and hear its letter ({@link HudBoxes#letter}), so the Layout page never handles the car's gear itself.
 */
final class HudShift {
    interface Listener {
        void onShift(String letter);
    }

    private static final HudShift SHARED = new HudShift();

    private final List<Listener> listeners = new ArrayList<>();
    private Event.Gear gear = Event.Gear.UNKNOWN;

    /** The one object the drive's feed and the Layout page share. */
    static HudShift shared() {
        return SHARED;
    }

    Event.Gear gear() {
        return gear;
    }

    /** The letter to show now: P, R, N or D, or the dash. */
    String letter() {
        return HudBoxes.letter(gear);
    }

    void listen(Listener l) {
        if (!listeners.contains(l)) {
            listeners.add(l);
        }
    }

    void unlisten(Listener l) {
        listeners.remove(l);
    }

    /** Takes the newest answer; null is unknown. */
    void set(Event.Gear next) {
        Event.Gear now = next == null ? Event.Gear.UNKNOWN : next;
        if (now == gear) {
            return;
        }
        gear = now;
        for (Listener l : new ArrayList<>(listeners)) {
            l.onShift(HudBoxes.letter(now));
        }
    }
}
