package com.zkerhub.link.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContextWrapper;
import android.content.Intent;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import java.io.File;

/**
 * The charging tracker's service (DECISIONS C2, C5, C6, C14, C15): declared in the manifest with no foreground type. It tracks one charging
 * session through {@link ChargeTracker} on one tick ({@link ChargeTicks}) and shows a silent notification with Stop and Open (the page, E4). It acts only on its own two
 * actions: a foreign intent is ignored while it runs and ends it with stopSelf(startId) when it does not. Other classes may only call start and
 * stop (ClassGate checks it). A start the system refuses, at the caller or at startForeground, is stored as a note for About and never swallowed.
 * It is never sticky, holds no wake lock and has no boot start. With DriveService, one of the two classes that may call startForeground.
 */
public class ChargeService extends Service {
    static final String ACTION_START = "com.zkerhub.link.app.CHARGE_START";
    static final String ACTION_STOP = "com.zkerhub.link.app.CHARGE_STOP";
    private static final String ORIGIN = "origin";
    private static final String CHANNEL = "charge_tracker";
    private static final int NOTIFICATION_ID = 3;

    /** What an intent's action asks for: only the two own actions count; null and every foreign action are ignored. */
    enum Ask { START, STOP, IGNORE }

    static Ask ask(String action) {
        if (ACTION_START.equals(action)) {
            return Ask.START;
        }
        return ACTION_STOP.equals(action) ? Ask.STOP : Ask.IGNORE;
    }

    /** The note About shows when the system refuses a start (X1, X2): where, and what it threw. */
    static String refusal(String where, RuntimeException e) {
        return where + " refused: " + e.getClass().getSimpleName();
    }

    /** The one way in for other classes: {@code origin} is one of the ChargeTracker origins. A refusal by the system is stored for About. */
    public static void start(ContextWrapper context, int origin) {
        try {
            context.startService(new Intent(context, ChargeService.class).setAction(ACTION_START).putExtra(ORIGIN, Integer.toString(origin)));
        } catch (RuntimeException e) {
            new ChargeStore.Prefs(context).setFailure(refusal("Start", e));
        }
    }

    /** The one way out for other classes. */
    public static void stop(ContextWrapper context) {
        context.stopService(new Intent(context, ChargeService.class));
    }

    private ChargeTracker tracker;
    private ChargeStore.Prefs store;
    private ChargeTicks ticks;
    private boolean foreground;
    private ChargeRules.State recordState;
    private long recordSince;

    private static int originOf(Intent intent) {
        try {
            return Integer.parseInt(intent.getStringExtra(ORIGIN));
        } catch (NumberFormatException e) {
            return ChargeTracker.WATCH;
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Ask ask = ask(intent == null ? null : intent.getAction());
        if (ask == Ask.START) {
            int origin = originOf(intent);
            if (tracker == null) {
                begin(origin, startId);
            } else {
                tracker.again(origin);
                showIfNeeded();
            }
        } else if (ask == Ask.STOP && tracker != null) {
            tracker.stop(ChargeRules.Reason.STOPPED);
            finish();
        } else if (tracker == null) {
            stopSelf(startId);
        }
        return START_NOT_STICKY;
    }

    private void begin(int origin, int startId) {
        store = new ChargeStore.Prefs(this);
        ChargeTracker t = new ChargeTracker(ChargeReader.real(), ChargeTicks.clock(), store, new File(getFilesDir(), "charge"));
        if (!t.begin(origin)) {
            stopSelf(startId);
            return;
        }
        tracker = t;
        ticks = new ChargeTicks(new Runnable() {
            @Override
            public void run() {
                onTick();
            }
        });
        ticks.start();
        showIfNeeded();
        record();
    }

    /** The status record for About and the home card (C19): the state, since when, the notification's words and this write's time; written on every tick and change. */
    private void record() {
        if (tracker == null || store == null || !tracker.visible()) {
            return;
        }
        long now = System.currentTimeMillis();
        ChargeRules.State state = tracker.state();
        if (state != recordState) {
            recordState = state;
            recordSince = now;
        }
        String[] note = tracker.note();
        store.setRecord(new ChargeRecord(state.name(), recordSince, SystemClock.elapsedRealtime(), ChargeRecord.boot(this), note[0], note[1]).encode());
    }

    /** The notification and the foreground start come only when the rules are out of OFF (C16); a refusal ends the tracker with a stored note (X1, X2). */
    private void showIfNeeded() {
        if (tracker == null || foreground || !tracker.visible()) {
            return;
        }
        try {
            startForeground(NOTIFICATION_ID, notification());
        } catch (RuntimeException e) {
            store.setFailure(refusal("Foreground start", e));
            ticks.stop();
            ticks = null;
            tracker = null;
            stopSelf();
            return;
        }
        foreground = true;
        store.setFailure(null);
    }

    private void onTick() {
        if (tracker == null) {
            return;
        }
        if (!tracker.poll()) {
            finish();
            return;
        }
        record();
        if (!foreground) {
            showIfNeeded();
        } else if (tracker.noteDue()) {
            getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification());
        }
    }

    private void finish() {
        if (store != null) {
            store.setRecord(null);
        }
        if (ticks != null) {
            ticks.stop();
            ticks = null;
        }
        tracker = null;
        if (foreground) {
            foreground = false;
            stopForeground(true);
        }
        stopSelf();
    }

    private Notification notification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Charging tracker", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 0, new Intent(this, ChargeService.class).setAction(ACTION_STOP), Theme.PENDING_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(this, 1, new Intent().setClassName(this, SettingsPages.CHARGE_SCREEN), Theme.PENDING_IMMUTABLE);
        String[] note = tracker.note();
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(getApplicationInfo().icon)
                .setContentTitle(note[0])
                .setContentText(note[1])
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(0, "Stop", stop).build())
                .addAction(new Notification.Action.Builder(0, "Open", open).build())
                .build();
    }

    /** Exit, the setting off or the system: an open session is closed with the reason, so no trace stays open. */
    @Override
    public void onDestroy() {
        if (ticks != null) {
            ticks.stop();
            ticks = null;
        }
        if (store != null) {
            store.setRecord(null);
        }
        if (tracker != null) {
            tracker.stop(store != null && !store.enabled() ? ChargeRules.Reason.TURNED_OFF : ChargeRules.Reason.EXIT);
            tracker = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
