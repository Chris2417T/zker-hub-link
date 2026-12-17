package com.zkerhub.link.app;

import android.app.Activity;

/**
 * Arm for the two screens that offer it, the home card and the setup page (designer-02 section 4): the one call that opens the overlay and then sends this screen's task
 * to the back, so the map or the last app is in front and not our screen under the car's blocker (F1). It never starts the drive; the line it returns is for the screen.
 */
final class SprintArm {
    /** Whether the current sprint was armed from Settings > Sprint (true) or the home page (false). */
    private static volatile boolean fromSettings;

    private SprintArm() {
    }

    static boolean fromSettings() {
        return fromSettings;
    }

    /**
     * Arms the stored measure; {@code simulated} is a developer-mode button only. Returns "" or the line to show. A real Arm whose safety notice is not accepted (SP43) arms nothing:
     * {@code askNotice} shows the notice on the screen and its accept button calls this again. The one gate for both screens.
     */
    static String arm(final Activity screen, AppPrefs prefs, boolean simulated, Runnable askNotice) {
        if (prefs.sprintNoticeNeeded(simulated)) {
            askNotice.run();
            return "";
        }
        return SprintOverlay.armNow(prefs.sprintMeasure(), SprintMeasure.SPLIT_AUTO, simulated, prefs.devMode(), new SprintOverlay.Back() {
            @Override
            public void toBack() {
                fromSettings = screen instanceof SettingsActivity;
                // a new allowlist member (moveTaskToBack): without it the page stays in front of the map and the blocker covers the overlay's view of the run
                screen.moveTaskToBack(true);
            }
        });
    }
}
