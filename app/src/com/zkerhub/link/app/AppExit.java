package com.zkerhub.link.app;

import android.app.ActivityManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;

/**
 * Exit (S120, S120b, S180): the one way the app ends everything, called by the hub's Exit button and by the drive notification's
 * Exit action. The drive, the probe's background watch, the screen check and the quick button's holds end, then every task of the
 * app is finished so a Settings task the rail opened goes too. Each step once, in this order. A service that is not running is
 * not started to stop it; stopService on one that is not running does nothing. The probe's service is named as a string only (S61). The charging tracker ends with its open session closed and held off for this plug-in (C5 O4).
 */
final class AppExit {
    private AppExit() {
    }

    static void all(Context c) {
        OpenStart.markExited();
        if (DriveService.running()) {
            c.stopService(new Intent(c, DriveService.class));
        }
        c.stopService(new Intent().setClassName(c, "com.zkerhub.link.readings.BackgroundWatch"));
        ChargeService.stop((ContextWrapper) c);
        ScreenCheck.get(c).off();
        QuickSession.shared().setHidden(false);
        QuickSession.shared().endSnooze();
        OpenStart.clearStopped();
        for (ActivityManager.AppTask t : ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getAppTasks()) {
            t.finishAndRemoveTask();
        }
    }
}
