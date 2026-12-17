package com.zkerhub.link.app;

/**
 * What the quick button holds only for the life of the process (DECISIONS S67, S73 G10): the snooze, "Hide everything" and
 * the visual switch. None of it is stored, so a killed process starts with everything shown. The snooze is kept as an end
 * time on the app's one clock, so it survives a drive stop and a sleep and is not tied to any one controller.
 */
final class QuickSession {
    private static QuickSession shared;

    private final Anim.Clock clock;
    /** When the snooze ends on the app's clock; 0 is no snooze, as the clock never reads 0 on a running device. */
    private long snoozeEnd;
    private boolean hidden;
    private boolean visualOff;
    private Power power;
    private Camera camera;

    /** What the quick panel asks of the running drive for "Mark camera here" (S126e). */
    interface Camera {
        /** Marks a user camera at the current GPS position and returns a short feedback message, or null on failure. */
        String markHere();

        /** Removes the most recently marked user camera (for Undo). */
        void undoLastMark();
    }

    /** What the quick panel asks of the running drive for the floating power bar: the drive's own closed state and its window (quick-hub Q1). */
    interface Power {
        /** True after the bar's Close, or the panel's hide, until it is shown again. */
        boolean floatClosed();

        /** Hides the bar for this drive ({@code true}, as the bar's Close button does) or shows it again. */
        void setFloatClosed(boolean closed);

        /** Docks the shown bar as a mini bar, as the strip's Minimize does; nothing while no bar shows. */
        void minimize();
    }

    QuickSession(Anim.Clock clock) {
        this.clock = clock;
    }

    /** The one session of this process: the drive service and the Settings screen share it. */
    static synchronized QuickSession shared() {
        if (shared == null) {
            shared = new QuickSession(Anim::now);
        }
        return shared;
    }

    /** The drive sets its hooks when it starts and clears them (null) when it ends, so the session never holds a dead service. */
    void setPower(Power p) {
        power = p;
    }

    /** The drive's power bar hooks, or null while no drive runs. */
    Power power() {
        return power;
    }

    void setCamera(Camera c) {
        camera = c;
    }

    Camera camera() {
        return camera;
    }

    boolean snoozing() {
        return clock.now() < snoozeEnd;
    }

    /** Whole minutes left, rounded up, for the item's face. */
    long snoozeMinutesLeft() {
        long left = Math.max(0, snoozeEnd - clock.now());
        long minute = Theme.MS_PER_S * Theme.S_PER_MIN;
        return (left + minute - 1) / minute;
    }

    /** The raw end time, to put back with {@link #restoreSnooze}; 0 when no snooze was set. */
    long snoozeEnd() {
        return snoozeEnd;
    }

    /** Starts a snooze of this many minutes, the stored length at the moment of the tap; a running one is not touched by a later change (S166). */
    void startSnooze(int minutes) {
        snoozeEnd = clock.now() + minutes * Theme.S_PER_MIN * Theme.MS_PER_S;
    }

    void restoreSnooze(long end) {
        snoozeEnd = end;
    }

    void endSnooze() {
        snoozeEnd = 0;
    }

    boolean hidden() {
        return hidden;
    }

    void setHidden(boolean on) {
        hidden = on;
        SprintSession sprint = SprintSession.active();
        if (on && sprint != null) {
            sprint.hide();
        }
    }

    /** Hide everything leaves only the quick button (S83): the rail window, with its sign, tiles and speed, is gone. */
    boolean railShown() {
        return !hidden;
    }

    /** The HUD sign shows when it is switched on and everything is not hidden. */
    boolean hudShown(boolean hudOn) {
        return hudOn && !hidden;
    }

    /** The screen edge shows when the look wants it and everything is not hidden. */
    boolean edgeShown(boolean lookWantsEdge) {
        return lookWantsEdge && !hidden;
    }

    boolean visualOff() {
        return visualOff;
    }

    void setVisualOff(boolean on) {
        visualOff = on;
    }

    /** True while a warning is held back by the snooze or the visual switch: the rail shows the crossed icon (S13). */
    boolean paused() {
        return snoozing() || visualOff;
    }
}
