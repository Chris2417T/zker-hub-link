package com.zkerhub.link.app;

/**
 * The sweep's motion (hud-edge-glow D3, D4a, D9): pure Java over the time since a side turned on. One run per on phase: the head leaves the run's start, reaches
 * its end after {@link Theme#SIGNAL_SWEEP_RUN_MS} less the tail, and the tail drains out after it; then nothing is drawn until the next on phase.
 */
final class SweepMotion {
    private SweepMotion() {
    }

    /** How far the whole shape (head and tail) has travelled after {@code elapsedMs}, from 0 to {@code half + tail}; never goes back. */
    static float travel(long elapsedMs, float half, float tail) {
        float p = Math.max(0f, Math.min(1f, elapsedMs / (float) Theme.SIGNAL_SWEEP_RUN_MS));
        return p * (half + tail);
    }

    /** The head's distance from the run's start: it stops at the end of the run while the tail drains. */
    static float head(long elapsedMs, float half, float tail) {
        return Math.min(half, travel(elapsedMs, half, tail));
    }

    /** The tail's far end, from the run's start; 0 until the head has gone a tail's length. */
    static float tailEnd(long elapsedMs, float half, float tail) {
        return Math.max(0f, travel(elapsedMs, half, tail) - tail);
    }

    /** Whether the run is still going (frames are needed). */
    static boolean running(long elapsedMs) {
        return elapsedMs >= 0 && elapsedMs < Theme.SIGNAL_SWEEP_RUN_MS;
    }

    /** The elapsed time the Layout page and the previews show: a fixed frame, the head at {@link Theme#SIGNAL_PREVIEW_HEAD_PCT} of the run. */
    static long previewElapsed() {
        return Theme.SIGNAL_SWEEP_RUN_MS * Theme.SIGNAL_PREVIEW_HEAD_PCT / Theme.PERCENT;
    }
}
