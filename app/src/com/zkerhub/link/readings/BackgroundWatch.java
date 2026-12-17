package com.zkerhub.link.readings;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * The one background part (owner's exception, PLAN.md): a foreground service used only by the eight watch steps
 * (GuidedSession.allowsBackgroundWatch: turn signal, AC limit, drive, Navigation sweep, factory 360, Sentry, explore, Regen sweep), for at
 * most the length the owner picked (5 to 30 minutes, {@link GuidedSession#WATCH_LENGTHS_MS}).
 * It reads nothing: the step's polling runs on {@link GuidedSession}'s own thread. The service only keeps the process at
 * foreground priority while the app is hidden, shows an ongoing notification and stops itself at the run's length as a
 * backup. Not sticky, no wake lock, no restart, no tap action.
 */
public final class BackgroundWatch extends Service {
    private static final String CHANNEL = "background_watch";
    private static final int NOTIFICATION_ID = 1;

    private static volatile boolean running;
    private static volatile boolean timedOut;
    private static volatile String failure;
    private static volatile String stepTitle;
    private static volatile long limitMs = GuidedSession.DEFAULT_WATCH_MS;

    private final Handler handler = new Handler(Looper.getMainLooper());

    /**
     * Forgets the last run, names the step the notification will show and sets how long this run may last (a length
     * the owner can pick, else 5 minutes). MainActivity then starts the service with a plain startService: when the 10 s countdown ends
     * (the app is on screen), or at once when the screen is hidden during the countdown (S158b; onPause, so the app is
     * still in the foreground). A hidden step whose service is not confirmed running ends (S158c). The service calls startForeground itself, so stopping it early can never trip the system's
     * foreground promise.
     */
    static void reset(String title, long limit) {
        running = false;
        timedOut = false;
        failure = null;
        stepTitle = title;
        limitMs = GuidedSession.validWatchLimit(limit);
    }

    /** How long the service may run: the run's length, read when it starts. */
    static long backstopMs() {
        return limitMs;
    }

    /** The notification's second line, naming the step being watched and how long it may run. */
    static String contentText(String title, long limit) {
        return (title == null || title.isEmpty() ? "Watching the current step" : "Watching: " + title)
                + ". Stops by itself after " + GuidedSession.minutesText(GuidedSession.validWatchLimit(limit)) + ".";
    }

    static void stop(Context context) {
        context.stopService(new Intent(context, BackgroundWatch.class));
    }

    /** True once the service has called startForeground and until it is destroyed. */
    static boolean running() {
        return running;
    }

    /** True if the service ended because it reached its own time limit. */
    static boolean timedOut() {
        return timedOut;
    }

    /** Why the service could not start, or null. */
    static String failure() {
        return failure;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Background watch", NotificationManager.IMPORTANCE_LOW));
            Notification n = new Notification.Builder(this, CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_menu_view)
                    .setContentTitle("Zker Hub Link: background watch on")
                    .setContentText(contentText(stepTitle, limitMs))
                    .setOngoing(true)
                    .build();
            startForeground(NOTIFICATION_ID, n);
            running = true;
            handler.removeCallbacksAndMessages(null);
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    timedOut = true;
                    stopSelf();
                }
            }, backstopMs());
        } catch (Throwable t) {
            failure = EcarxReader.describe(t);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
