package com.zkerhub.link.readings;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * What the background watch and the app screen did during one guided step, written to the capture as ordinary
 * {@code read} lines on two probe endpoints (not as markers: markers mean a step started or ended). Pure Java and
 * thread-safe (the UI thread, the service check and the polling thread all call it).
 *
 * <p>A watch goes countdown → on → off. It ends exactly once: after the first {@code off} or {@code failed}, later
 * ones are ignored, so a switch-off and the time limit landing together write one {@code off}.</p>
 */
final class WatchEvents {
    static final String WATCH = "probe:backgroundWatch";
    static final String SCREEN = "probe:screen";
    /** Most lines (both endpoints) one step may write; these lines are outside MAX_READS, so they need their own cap. */
    static final int MAX_LINES = 200;

    private enum State { IDLE, COUNTDOWN, ON }

    private final Capture capture;
    private final GuidedSession.Clock clock;
    private final String stepId;
    private final long markerAt;
    private final Map<String, String> last = new HashMap<>();
    private State state = State.IDLE;
    private boolean hidden;
    private int pollsWhileHidden;
    private int written;
    private int dropped;
    private boolean summarised;

    WatchEvents(Capture capture, GuidedSession.Clock clock, String stepId, long markerAt) {
        this.capture = capture;
        this.clock = clock;
        this.stepId = stepId;
        this.markerAt = markerAt;
    }

    /** The 10 s countdown began. False if a countdown or the watch is already running. */
    synchronized boolean countdown() {
        if (state != State.IDLE) {
            return false;
        }
        state = State.COUNTDOWN;
        write(WATCH, "countdown");
        return true;
    }

    /** The service confirmed it is running in the foreground. False unless a countdown was running. */
    synchronized boolean on() {
        if (state != State.COUNTDOWN) {
            return false;
        }
        state = State.ON;
        write(WATCH, "on");
        return true;
    }

    /** The countdown or the watch ended. False (and nothing written) if neither was running. */
    synchronized boolean off(String reason) {
        if (state == State.IDLE) {
            return false;
        }
        state = State.IDLE;
        write(WATCH, "off: " + reason);
        return true;
    }

    /** The service could not start. Counts as the end of that watch. */
    synchronized boolean failed(String error) {
        if (state != State.COUNTDOWN) {
            return false;
        }
        state = State.IDLE;
        write(WATCH, "failed: " + error);
        return true;
    }

    synchronized boolean isOn() {
        return state == State.ON;
    }

    synchronized void shown() {
        write(SCREEN, "shown");
    }

    synchronized void hidden() {
        if (!hidden) {
            hidden = true;
            pollsWhileHidden = 0;
            write(SCREEN, "hidden");
        }
    }

    /** One poll happened (polling thread). Counted only while the screen is hidden. */
    synchronized void polled() {
        if (hidden) {
            pollsWhileHidden++;
        }
    }

    /** The screen is back; false if it was not hidden. */
    synchronized boolean back() {
        if (!hidden) {
            return false;
        }
        hidden = false;
        write(SCREEN, String.format(Locale.US, "shown · %d polls while hidden", pollsWhileHidden));
        return true;
    }

    /**
     * The last line, written when the step ends, only if lines were left out: how many, and the last watch state (so
     * the final "off" is never lost to the cap). False if nothing was written.
     */
    synchronized boolean summary() {
        if (dropped == 0 || summarised) {
            return false;
        }
        summarised = true;
        long at = clock.now();
        capture.read(at, WATCH, stepId, at - markerAt, null,
                dropped + " events not written; last watch state: " + last.get(WATCH));
        return true;
    }

    private void write(String endpoint, String value) {
        String before = last.get(endpoint);
        last.put(endpoint, value);
        // One line is kept back for summary()
        if (written >= MAX_LINES - 1) {
            dropped++;
            return;
        }
        long at = clock.now();
        capture.read(at, endpoint, stepId, at - markerAt, before, value);
        written++;
    }

    /** Milliseconds as m:ss, rounded up so "0:00" only shows when the time is really up. */
    static String mmss(long ms) {
        long s = secondsUp(ms);
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    /** Whole seconds left, rounded up; never negative. */
    static long secondsUp(long ms) {
        return ms <= 0 ? 0 : (ms + 999) / 1000;
    }
}
