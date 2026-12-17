package com.zkerhub.link.app;

import java.util.HashMap;
import java.util.Map;

/**
 * The Undo bar's entry without its view (DECISIONS S64, S65, S111): the values kept from the first change of each key in a
 * series, and the {@link UndoWindow} that says how long the entry lasts. Plain Java, so the tests run the real rules.
 */
final class UndoSeries {
    private final UndoWindow window;
    private Map<String, Object> pending;
    private Object owner;

    UndoSeries(Anim.Clock clock, long ms, UndoWindow.Timer timer) {
        window = new UndoWindow(clock, ms, timer);
    }

    /**
     * A change is about to be stored: keeps the first value of each key in this series, and starts the window again. When two
     * changes name different owners (the Layout page's HUD modes, S129e 7) they are different series: the first one's values are
     * dropped, so one Undo never takes back a drag in another mode, even within the window. A change with no owner joins whichever
     * series is open.
     */
    void changing(Object owner, Map<String, Object> now, String... keys) {
        if (owner != null && this.owner != null && !owner.equals(this.owner)) {
            pending = null;
        }
        if (owner != null) {
            this.owner = owner;
        }
        changing(now, keys);
    }

    /** A change is about to be stored: keeps the first value of each key in this series, and starts the window again. */
    void changing(Map<String, Object> now, String... keys) {
        if (pending == null) {
            pending = new HashMap<>();
        }
        for (String key : keys) {
            if (!pending.containsKey(key)) {
                pending.put(key, now.get(key));
            }
        }
        window.change();
    }

    /** A new value in a series already open. */
    void change() {
        window.change();
    }

    void hold() {
        window.hold();
    }

    void release() {
        window.release();
    }

    /** The timer fired: true when the bar should hide now, and the entry is gone. */
    boolean fire() {
        if (!window.fire()) {
            return false;
        }
        pending = null;
        return true;
    }

    /** Undo: closes the window and returns the values to put back, or null when there is no entry. */
    Map<String, Object> undo() {
        window.close();
        return pending;
    }

    boolean holding() {
        return window.holding();
    }

    boolean open() {
        return window.open();
    }

    /** Entry kept, for the tests. */
    Map<String, Object> entry() {
        return pending;
    }
}
