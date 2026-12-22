package com.zkerhub.link.app;

import android.app.ActivityManager;
import android.content.Context;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * About's "Background" rows (charge-tracker E4, C2, T40): whether the charging tracker, the drive's service and, in developer mode, the probe's watch run, each a dot and a
 * line from {@link ChargeText}. Read-only: the tracker from the status record the service writes and the stored settings, the drive from its own flag, the
 * watch from the app's running services by class name. The one-second tick runs only while the page's rule ({@link SettingsPages#chargeRowsWanted})
 * says About is shown and focused; the page asks for it through {@link #start} and ends it through {@link #stop}.
 */
final class ChargeAbout {
    /** Whether the rows are on show now: the page decides from its own state. */
    interface Wanted {
        boolean now();
    }

    private final Context context;
    private final AppPrefs app;
    private final Wanted wanted;
    private final ChargeStatus status;
    private final ChargeStore.Prefs store;
    private TextView tracker;
    private TextView drive;
    private TextView watch;
    private Anim.Every every;

    ChargeAbout(Context context, AppPrefs app, Wanted wanted) {
        this.context = context;
        this.app = app;
        this.wanted = wanted;
        this.status = new ChargeStatus(context);
        this.store = new ChargeStore.Prefs(context);
    }

    /** The rows, written now. A tick is made but not started: {@link #start} does that when the rule allows. */
    LinearLayout build() {
        stop();
        LinearLayout card = Ui.card(context);
        card.addView(Ui.text(context, "Background", true, false));
        tracker = row(card, "Charging tracker");
        drive = row(card, "Drive (speed-limit service)");
        // The probe's watch is a developer tool: no row for it while developer mode is off (home-cards HC29)
        watch = app.devMode() ? row(card, "Probe background watch") : null;
        update();
        every = new Anim.Every(Theme.Timing.CHARGE_ABOUT, new Runnable() {
            @Override
            public void run() {
                if (wanted.now()) {
                    update();
                } else {
                    stop();
                }
            }
        });
        return card;
    }

    private TextView row(LinearLayout card, String name) {
        LinearLayout r = Ui.row(context);
        r.addView(Ui.text(context, name, false, true), Ui.weighted(context, 1, false));
        TextView chip = Ui.chip(context, HomeCards.GREY, "");
        r.addView(chip, Ui.wrap(context, true));
        card.addView(r, Ui.below(context, -1));
        return chip;
    }

    /** Writes a row's words when they changed and its colour when its state did, so a state that changes under the same words still shows. */
    private void show(TextView chip, int state, String line) {
        if (!line.contentEquals(chip.getText())) {
            chip.setText(line);
        }
        if (!Integer.valueOf(state).equals(chip.getTag())) {
            chip.setTag(state);
            Ui.paintPill(context, chip, state);
        }
    }

    private void update() {
        String[] note = status.note();
        boolean tracking = store.enabled() && note != null;
        String[] live = tracking ? note : null;
        show(tracker, HomeCards.trackerState(store.enabled(), store.holdWall(), store.failure(), live),
                ChargeText.trackerLine(store.enabled(), store.holdWall(), store.holdReason(), store.failure(), live));
        boolean driving = DriveService.running();
        show(drive, HomeCards.driveState(driving, GpsInputs.permitted(context), android.provider.Settings.canDrawOverlays(context)),
                ChargeText.driveLine(driving, app.devMode() && app.keepSign()));
        if (watch != null) {
            boolean watching = watchRunning();
            show(watch, HomeCards.watchState(watching), ChargeText.watchLine(watching));
        }
    }

    /** Whether the probe's watch runs: the class names of this app's running services, read by name, with no bind. */
    private boolean watchRunning() {
        List<String> names = new ArrayList<>();
        for (ActivityManager.RunningServiceInfo info : ((ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE)).getRunningServices(Theme.SERVICES_LISTED_MAX)) {
            names.add(info.service.getClassName());
        }
        return SettingsPages.watchRunning(names);
    }

    /** Writes the rows and starts the tick, when the page's rule says they are on show. */
    void start() {
        if (every != null && wanted.now()) {
            update();
            every.start();
        }
    }

    void stop() {
        if (every != null) {
            every.stop();
        }
    }
}
