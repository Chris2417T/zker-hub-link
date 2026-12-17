package com.zkerhub.link.app;

/**
 * How long the Undo bar stays (DECISIONS S64, S65, S111): the toast time after the last change, and exactly one toast time after
 * the lift of a slider drag. While a drag that changed the value is held the bar does not hide, however long the finger rests;
 * its countdown starts at the lift. The window owns one timer, set again by every change and by the lift, and never by the timer
 * itself. Holds no view: the owner hides the bar when {@link #fire()} says so.
 */
final class UndoWindow {
    /** The one timer: {@code after} sets it to fire in ms (replacing any earlier setting), {@code cancel} stops it. */
    interface Timer {
        void after(long ms);

        void cancel();
    }

    private final Anim.Clock clock;
    private final long ms;
    private final Timer timer;
    private boolean live;
    private boolean held;
    private long deadline;

    UndoWindow(Anim.Clock clock, long ms, Timer timer) {
        this.clock = clock;
        this.ms = ms;
        this.timer = timer;
    }

    /** A change was made: the window is open and its countdown starts again. */
    void change() {
        live = true;
        deadline = clock.now() + ms;
        timer.cancel();
        timer.after(ms);
    }

    /** A drag that changes the value starts: the bar stays until {@link #release()}. */
    void hold() {
        held = true;
    }

    /** The drag is over: the countdown starts at the lift. */
    void release() {
        held = false;
        change();
    }

    boolean holding() {
        return held;
    }

    /** Open while a drag is held, or until the deadline. */
    boolean open() {
        return live && (held || clock.now() < deadline);
    }

    /** The timer fired: true when the bar should hide now. A held drag keeps it; the lift sets the timer again. */
    boolean fire() {
        if (held) {
            return false;
        }
        close();
        return true;
    }

    /** Undone, or gone. */
    void close() {
        live = false;
        held = false;
        timer.cancel();
    }
}
