package com.zkerhub.link.readings;

/**
 * The bookkeeping of one countdown: whether the service has been asked to start, and when (S158b). The ask happens once,
 * whether the countdown ended or the screen was hidden first; after it the countdown is over. Pure Java (unit tested).
 */
final class WatchAsk {
    private boolean asked;
    private long askedAt;

    /** True the first time only: the caller must start the service now. */
    synchronized boolean begin(long nowMs) {
        if (asked) {
            return false;
        }
        asked = true;
        askedAt = nowMs;
        return true;
    }

    synchronized boolean asked() {
        return asked;
    }

    /** When the service was asked; meaningful only once {@link #asked()}. */
    synchronized long askedAt() {
        return askedAt;
    }
}
