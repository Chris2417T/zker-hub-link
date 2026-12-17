package com.zkerhub.link.app;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.List;

/** Reads, for the About line (N1), what the system holds for the drive's notification. It posts, cancels and changes nothing. */
final class NotifyReader {
    private NotifyReader() {
    }

    static String read(Context context) {
        String chosen = DriveService.channelFor(new AppPrefs(context).driveNotifQuiet());
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = nm.getNotificationChannel(chosen);
        List<NotifyInfo.Active> active = new ArrayList<>();
        for (StatusBarNotification n : nm.getActiveNotifications()) {
            active.add(new NotifyInfo.Active(n.getId(), n.getPackageName(), n.getNotification().getChannelId()));
        }
        return NotifyInfo.line(nm.areNotificationsEnabled(), chosen,
                channel == null ? null : channel.getImportance(), active);
    }
}
