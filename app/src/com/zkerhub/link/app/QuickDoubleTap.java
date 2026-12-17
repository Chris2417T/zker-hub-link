package com.zkerhub.link.app;

/**
 * The quick button's double tap (CP44): a tap within the double-tap time of the one before it, with no drag in either, is the double. Pure timing, no view.
 * A double ends the pair, so a third tap is a first one.
 */
final class QuickDoubleTap {
    private boolean pending;
    private long at;

    /** A tap at {@code now} ms; true when it is the second of a pair within {@code window} ms. */
    boolean tap(long now, long window) {
        if (pending && now - at <= window) {
            pending = false;
            return true;
        }
        pending = true;
        at = now;
        return false;
    }

    /** A drag began: the tap before it no longer counts. */
    void drag() {
        pending = false;
    }
}
