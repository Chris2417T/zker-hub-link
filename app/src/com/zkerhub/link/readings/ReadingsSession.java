package com.zkerhub.link.readings;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;

/**
 * What the Car readings screen shows and keeps, held for the process and not by the screen (S152 O2). The capture, the
 * guided session, the board and the running step's state live here, so a screen that closes (developer mode turned off, Back,
 * a redraw for day or night) leaves a running background watch with its data, and a screen that opens again finds the step
 * still running. Memory only: nothing is saved, and it is gone when the process ends. The screen attaches a {@link Sink} while
 * it is open; updates reach it on the main thread.
 */
final class ReadingsSession {
    /** What the open screen draws; every call runs on the main thread. */
    interface Sink {
        void liveChanged();

        void changesChanged();

        void timedOut(String stepId);

        /** The Navigation sweep has a new line for the screen. */
        void navChanged();
    }

    /** The changes list keeps this many lines, newest first. */
    private static final int MAX_CHANGE_LINES = 12;

    private static ReadingsSession instance;

    static synchronized ReadingsSession get() {
        if (instance == null) {
            instance = new ReadingsSession();
        }
        return instance;
    }

    final GuidedSession.Clock wallClock = new GuidedSession.Clock() {
        @Override
        public long now() {
            return System.currentTimeMillis();
        }
    };
    final Capture capture = new Capture(System.currentTimeMillis(), BuildInfo.LABEL);
    final GuidedSession guided = new GuidedSession(capture, wallClock, new GuidedSession.Clock() {
        @Override
        public long now() {
            return SystemClock.elapsedRealtime();
        }
    });
    final EcarxReader reader = new EcarxReader();
    final ResultBoard board = new ResultBoard();
    /** The transfer on show for the QR screen; it lives with the capture, so Back and reopen keep the same id. */
    final QrFrames.Memo qrMemo = new QrFrames.Memo();

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Sink sink;

    /** Clear capture (never while a step or the checks run): a fresh capture, read count, results board and QR transfer. */
    void clearCapture() {
        capture.clear(System.currentTimeMillis());
        guided.resetReads();
        board.clear();
        qrMemo.clear();
    }

    /** A group of checks is running; one at a time. */
    volatile boolean busy;
    /** The background watch switch; on each time the process starts, never saved. */
    volatile boolean watchSwitchOn = true;
    /** The running watch-capable step's events, else null. Read from the polling thread too. */
    volatile WatchEvents watchEvents;
    /** SystemClock.elapsedRealtime() when the running step's time limit ends. */
    volatile long stepDeadline;
    /** The line under the watch switch. */
    volatile String watchMessage;
    /** The step now running or last run, its watch length, and whether its answer came after the time limit. */
    volatile int stepIndex = -1;
    volatile long chosenMs = GuidedSession.DEFAULT_WATCH_MS;
    volatile boolean answeredLate;
    /** The line under the drive step's "I just did" buttons: what happened to the last tap of this run. */
    volatile String tapMessage;
    /** The Navigation sweep's marks for the running step (it reads on its own thread and outlives a redrawn screen), else null. */
    volatile NavSweep nav;
    /** The Sign and speed step's answer to the question asked before it starts (Yes, No, Don't know), or null until answered; cleared when a run ends. */
    volatile String signBefore;
    /** The Every value run now going, for its "Sign seen" button. */
    volatile EveryValue every;
    /** The Raw capture run now going, for its "Sign seen" button. */
    volatile RawCapture raw;
    private String live = "";
    private final List<String> changeLines = new ArrayList<>();

    private ReadingsSession() {
    }

    void attach(Sink s) {
        sink = s;
    }

    /** Only the screen that attached it may let go (a newer screen may already have taken over). */
    void detach(Sink s) {
        if (sink == s) {
            sink = null;
        }
    }

    /** A new run of a step starts: the lines of the last run go. */
    void beginRun(int index, long watchMs) {
        synchronized (this) {
            stepIndex = index;
            chosenMs = watchMs;
            answeredLate = false;
            tapMessage = null;
            live = "";
            changeLines.clear();
        }
    }

    synchronized String live() {
        return live;
    }

    /** From any thread. */
    void live(String text) {
        synchronized (this) {
            live = text;
        }
        main.post(new Runnable() {
            @Override
            public void run() {
                Sink s = sink;
                if (s != null) {
                    s.liveChanged();
                }
            }
        });
    }

    /** From any thread: one change line, newest first. */
    void change(String line) {
        synchronized (this) {
            changeLines.add(0, line);
            while (changeLines.size() > MAX_CHANGE_LINES) {
                changeLines.remove(changeLines.size() - 1);
            }
        }
        main.post(new Runnable() {
            @Override
            public void run() {
                Sink s = sink;
                if (s != null) {
                    s.changesChanged();
                }
            }
        });
    }

    /** The changes list as the screen shows it; empty when there is none. */
    synchronized String changesText() {
        if (changeLines.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("Changes seen (newest first):");
        for (String l : changeLines) {
            sb.append('\n').append(l);
        }
        return sb.toString();
    }

    /**
     * From the sweep's thread: its message changed. Goes to the screen open now, not to the one that started the sweep, so a
     * screen redrawn or recreated meanwhile still shows it.
     */
    void navChanged() {
        main.post(new Runnable() {
            @Override
            public void run() {
                Sink s = sink;
                if (s != null) {
                    s.navChanged();
                }
            }
        });
    }

    /** From the polling thread: the step stopped at its time limit. Posted to the main thread, which records it on the board. */
    void timedOut(final String stepId) {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (answeredLate) {
                    return;
                }
                for (GuidedSession.Step s : GuidedSession.STEPS) {
                    if (s.id.equals(stepId)) {
                        board.step(s.id, s.title, "stopped after its time limit", guided.stepChanges());
                    }
                }
                Sink open = sink;
                if (open != null) {
                    open.timedOut(stepId);
                }
            }
        });
    }
}
