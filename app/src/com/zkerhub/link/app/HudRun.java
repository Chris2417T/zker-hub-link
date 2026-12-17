package com.zkerhub.link.app;

/**
 * The Settings Preview on the real HUD (DECISIONS S144, S144a, S144b, S144c): while the Preview runs and the "Also on HUD" switch is on,
 * the made-up warning is played on the HUD window instead of its real sign. It is a sign handed to the window and never a part of
 * the engine's state, so the rail and the screen edge never see it. The one {@link Stage} is the window side; this class decides when
 * to join, play and leave.
 */
final class HudRun {
    /** The HUD window side of the Preview. */
    interface Stage {
        /** Finds the window to play on: the drive's or a page's open window, or, when no drive runs, one made here. False when there is none. */
        boolean begin(boolean driving, SignState first);

        /** True while the window still shows the sign this Preview gave it; a real warning, a closed window or a new owner end that. */
        boolean playing();

        /** The window shows this sign instead of its real one. */
        void play(SignState sign);

        /** The window shows its real sign again, and a window made for the Preview is closed. Safe to call twice. */
        void end();

        /** The Preview is over and no drive took the HUD: a page window it replaced comes back, exactly as it was, in this same call (S144c). */
        void restore();

        /** A drive ended the Preview: no page window is to come back for it, now or at a later end (S144f). */
        void forget();

        /** The text of the real sign now; while driving the Preview shows it, never the made-up limit (S144b O1). */
        String restText();
    }

    private final Stage stage;
    private boolean active;
    private boolean lost;

    HudRun(Stage stage) {
        this.stage = stage;
    }

    /**
     * Whether the HUD part may play (S144a, S144b O3 to O5): the switch is on, a HUD display exists, the HUD sign is on, nothing is
     * hidden, snoozed or switched off, and no real caution or warning shows ({@code real}). A real warning also stops the whole Preview elsewhere.
     */
    static boolean wanted(boolean switchOn, boolean found, boolean hudOn, boolean hidden, boolean paused, boolean real) {
        return switchOn && found && hudOn && !hidden && !paused && !real;
    }

    boolean active() {
        return active;
    }

    /** The number the HUD shows: the real limit while the car is moving, the made-up one otherwise (S144b O1, S144e). */
    String text(boolean moving) {
        return moving ? stage.restText() : Theme.HUD_PREVIEW_TEXT;
    }

    /**
     * One step, at every frame and at every change of a setting. {@code running}: the Preview runs; {@code sign}: the made-up sign
     * for this moment (null when it does not run). Joins at the current phase, leaves at once when not wanted or not running, and
     * opens its own window again when the one it plays on closes while no drive runs (row 8), and gives up when no window can be had, until the
     * Preview has stopped. When it ends with no drive it asks the stage to restore a page window it replaced (S144c).
     */
    void sync(boolean wanted, boolean running, boolean driving, SignState sign) {
        if (!running) {
            lost = false;
        }
        if (!wanted || !running) {
            finish(driving);
            return;
        }
        if (lost) {
            return;
        }
        if (!active) {
            if (!stage.begin(driving, sign)) {
                lost = true;
                return;
            }
            active = true;
        } else if (!stage.playing()) {
            // Row 8: a window it plays on closed while no drive runs (a page window): it opens its own again and goes on. A drive
            // starting or stopping, or a real warning, ends the Preview instead (S144c), so there is no reopen then.
            active = false;
            stage.end();
            if (driving) {
                stage.forget();
            }
            if (driving || !stage.begin(driving, sign)) {
                lost = true;
                return;
            }
            active = true;
        }
        stage.play(sign);
    }

    private void finish(boolean driving) {
        if (active) {
            active = false;
            stage.end();
            if (driving) {
                stage.forget();
            } else {
                stage.restore();
            }
        }
    }
}
